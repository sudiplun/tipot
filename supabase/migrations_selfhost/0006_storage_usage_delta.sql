DROP TRIGGER IF EXISTS files_update_storage_usage ON public.files;
DROP FUNCTION IF EXISTS public.update_storage_usage();

CREATE OR REPLACE FUNCTION public.apply_storage_usage_delta()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
  IF TG_OP = 'INSERT' THEN
    INSERT INTO public.storage (id, b2_size)
    VALUES (NEW.user_id, NEW.size)
    ON CONFLICT (id) DO UPDATE SET b2_size = public.storage.b2_size + EXCLUDED.b2_size;
  ELSIF TG_OP = 'DELETE' THEN
    UPDATE public.storage
    SET b2_size = GREATEST(b2_size - OLD.size, 0)
    WHERE id = OLD.user_id;
  ELSIF NEW.user_id IS DISTINCT FROM OLD.user_id THEN
    UPDATE public.storage
    SET b2_size = GREATEST(b2_size - OLD.size, 0)
    WHERE id = OLD.user_id;
    INSERT INTO public.storage (id, b2_size)
    VALUES (NEW.user_id, NEW.size)
    ON CONFLICT (id) DO UPDATE SET b2_size = public.storage.b2_size + EXCLUDED.b2_size;
  ELSE
    UPDATE public.storage
    SET b2_size = GREATEST(b2_size + NEW.size - OLD.size, 0)
    WHERE id = NEW.user_id;
  END IF;
  RETURN NULL;
END;
$$;

DROP TRIGGER IF EXISTS files_storage_usage_insert ON public.files;
CREATE TRIGGER files_storage_usage_insert
  AFTER INSERT ON public.files
  FOR EACH ROW
  EXECUTE FUNCTION public.apply_storage_usage_delta();

DROP TRIGGER IF EXISTS files_storage_usage_delete ON public.files;
CREATE TRIGGER files_storage_usage_delete
  AFTER DELETE ON public.files
  FOR EACH ROW
  EXECUTE FUNCTION public.apply_storage_usage_delta();

DROP TRIGGER IF EXISTS files_storage_usage_update ON public.files;
CREATE TRIGGER files_storage_usage_update
  AFTER UPDATE OF size, user_id ON public.files
  FOR EACH ROW
  WHEN (OLD.size IS DISTINCT FROM NEW.size OR OLD.user_id IS DISTINCT FROM NEW.user_id)
  EXECUTE FUNCTION public.apply_storage_usage_delta();

UPDATE public.storage SET b2_size = 0
WHERE NOT EXISTS (SELECT 1 FROM public.files f WHERE f.user_id = public.storage.id);

INSERT INTO public.storage (id, b2_size)
SELECT f.user_id, COALESCE(SUM(f.size), 0)
FROM public.files f
GROUP BY f.user_id
ON CONFLICT (id) DO UPDATE SET b2_size = EXCLUDED.b2_size;
