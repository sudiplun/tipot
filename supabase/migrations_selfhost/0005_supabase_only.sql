DO $$
BEGIN
  IF NOT EXISTS (
    SELECT FROM pg_class c
    JOIN pg_namespace n ON n.oid = c.relnamespace
    WHERE n.nspname = 'storage' AND c.relname = 'objects'
  ) THEN
    RAISE EXCEPTION
      'storage.objects not found - run this file after the Storage service has initialized (or re-run it later)';
  END IF;

  INSERT INTO storage.buckets (id, name, public)
  VALUES ('media', 'media', false)
  ON CONFLICT (id) DO NOTHING;

  DROP POLICY IF EXISTS "media_storage_select_own" ON storage.objects;
  CREATE POLICY "media_storage_select_own"
    ON storage.objects FOR SELECT
    TO authenticated
    USING (
      bucket_id = 'media'
      AND (storage.foldername(name))[1] = auth.uid()::text
    );

  DROP POLICY IF EXISTS "media_storage_insert_own" ON storage.objects;
  CREATE POLICY "media_storage_insert_own"
    ON storage.objects FOR INSERT
    TO authenticated
    WITH CHECK (
      bucket_id = 'media'
      AND (storage.foldername(name))[1] = auth.uid()::text
    );

  DROP POLICY IF EXISTS "media_storage_update_own" ON storage.objects;
  CREATE POLICY "media_storage_update_own"
    ON storage.objects FOR UPDATE
    TO authenticated
    USING (
      bucket_id = 'media'
      AND (storage.foldername(name))[1] = auth.uid()::text
    )
    WITH CHECK (
      bucket_id = 'media'
      AND (storage.foldername(name))[1] = auth.uid()::text
    );

  DROP POLICY IF EXISTS "media_storage_delete_own" ON storage.objects;
  CREATE POLICY "media_storage_delete_own"
    ON storage.objects FOR DELETE
    TO authenticated
    USING (
      bucket_id = 'media'
      AND (storage.foldername(name))[1] = auth.uid()::text
    );
END $$;

GRANT INSERT, DELETE ON public.files TO authenticated;

DROP POLICY IF EXISTS "files_insert_own" ON public.files;
CREATE POLICY "files_insert_own"
  ON public.files FOR INSERT
  TO authenticated
  WITH CHECK (user_id = auth.uid());

DROP POLICY IF EXISTS "files_delete_own" ON public.files;
CREATE POLICY "files_delete_own"
  ON public.files FOR DELETE
  TO authenticated
  USING (user_id = auth.uid());

CREATE OR REPLACE FUNCTION public.update_storage_usage()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
  uid UUID;
  total BIGINT;
BEGIN
  IF TG_OP = 'DELETE' THEN
    uid := OLD.user_id;
  ELSE
    uid := NEW.user_id;
  END IF;

  SELECT COALESCE(SUM(size), 0) INTO total
  FROM public.files
  WHERE user_id = uid;

  INSERT INTO public.storage (id, b2_size)
  VALUES (uid, total)
  ON CONFLICT (id) DO UPDATE SET b2_size = EXCLUDED.b2_size;

  RETURN COALESCE(NEW, OLD);
END;
$$;

DROP TRIGGER IF EXISTS files_update_storage_usage ON public.files;
CREATE TRIGGER files_update_storage_usage
  AFTER INSERT OR UPDATE OR DELETE ON public.files
  FOR EACH ROW
  EXECUTE FUNCTION public.update_storage_usage();

CREATE TABLE IF NOT EXISTS public.sync_events (
  id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id    UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  device_id  TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_sync_events_user_created
  ON public.sync_events (user_id, created_at);

GRANT SELECT ON public.sync_events TO authenticated;
GRANT ALL ON public.sync_events TO service_role;

ALTER TABLE public.sync_events ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "sync_events_select_own" ON public.sync_events;
CREATE POLICY "sync_events_select_own"
  ON public.sync_events FOR SELECT
  TO authenticated
  USING (user_id = auth.uid());

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_publication_tables
    WHERE pubname = 'supabase_realtime'
      AND schemaname = 'public'
      AND tablename = 'sync_events'
  ) THEN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.sync_events;
  END IF;
END $$;

CREATE OR REPLACE FUNCTION public.handle_new_user()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN

  INSERT INTO public.storage (id)
  VALUES (new.id)
  ON CONFLICT (id) DO NOTHING;

  INSERT INTO public.profiles (id, email, type, updated_at)
  VALUES (new.id, new.email, 0, (extract(epoch from now()) * 1000)::BIGINT)
  ON CONFLICT (id) DO NOTHING;

  INSERT INTO public.plans (rc_id, user_id, b2_limit, expires_at, devices)
  VALUES (NULL, new.id, 5368709120, 9999999999999, 3);

  RETURN NEW;
END;
$$;

INSERT INTO public.plans (rc_id, user_id, b2_limit, expires_at, devices)
SELECT NULL, u.id, 5368709120, 9999999999999, 3
FROM auth.users u
WHERE NOT EXISTS (
  SELECT 1 FROM public.plans p WHERE p.user_id = u.id
);

DROP TABLE IF EXISTS public.server;
