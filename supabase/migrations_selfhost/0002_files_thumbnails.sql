CREATE TABLE IF NOT EXISTS public.files (
  id             TEXT PRIMARY KEY,
  user_id        UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  key_cipher     TEXT NOT NULL,
  key_nonce      TEXT NOT NULL,
  parts          INTEGER NOT NULL,
  size           BIGINT NOT NULL,
  parts_uploaded INTEGER NOT NULL DEFAULT 0,
  uploaded_at    BIGINT NOT NULL DEFAULT 0,
  b2_id          TEXT,
  token          TEXT,
  expires        BIGINT
);

CREATE INDEX IF NOT EXISTS idx_files_user_id ON public.files (user_id);

GRANT SELECT, INSERT, UPDATE, DELETE ON public.files TO service_role;
GRANT SELECT, UPDATE ON public.files TO authenticated;

ALTER TABLE public.files ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "files_select_own" ON public.files;
CREATE POLICY "files_select_own"
  ON public.files FOR SELECT
  TO authenticated
  USING (user_id = auth.uid());

DROP POLICY IF EXISTS "files_update_own" ON public.files;
CREATE POLICY "files_update_own"
  ON public.files FOR UPDATE
  TO authenticated
  USING (user_id = auth.uid())
  WITH CHECK (user_id = auth.uid());

CREATE TABLE IF NOT EXISTS public.thmbs (
  id           TEXT PRIMARY KEY,
  cipher_nonce TEXT NOT NULL,
  key_cipher   TEXT NOT NULL,
  key_nonce    TEXT NOT NULL
);

GRANT SELECT, INSERT, UPDATE, DELETE ON public.thmbs TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.thmbs TO service_role;

ALTER TABLE public.thmbs ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "thmbs_select_own" ON public.thmbs;
CREATE POLICY "thmbs_select_own"
  ON public.thmbs FOR SELECT
  TO authenticated
  USING (id LIKE auth.uid()::text || '|%');

DROP POLICY IF EXISTS "thmbs_insert_own" ON public.thmbs;
CREATE POLICY "thmbs_insert_own"
  ON public.thmbs FOR INSERT
  TO authenticated
  WITH CHECK (id LIKE auth.uid()::text || '|%');

DROP POLICY IF EXISTS "thmbs_update_own" ON public.thmbs;
CREATE POLICY "thmbs_update_own"
  ON public.thmbs FOR UPDATE
  TO authenticated
  USING (id LIKE auth.uid()::text || '|%')
  WITH CHECK (id LIKE auth.uid()::text || '|%');

DROP POLICY IF EXISTS "thmbs_delete_own" ON public.thmbs;
CREATE POLICY "thmbs_delete_own"
  ON public.thmbs FOR DELETE
  TO authenticated
  USING (id LIKE auth.uid()::text || '|%');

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
  VALUES ('thmbs', 'thmbs', false)
  ON CONFLICT (id) DO NOTHING;

  DROP POLICY IF EXISTS "thmbs_storage_select_own" ON storage.objects;
  CREATE POLICY "thmbs_storage_select_own"
    ON storage.objects FOR SELECT
    TO authenticated
    USING (
      bucket_id = 'thmbs'
      AND (storage.foldername(name))[1] = auth.uid()::text
    );

  DROP POLICY IF EXISTS "thmbs_storage_insert_own" ON storage.objects;
  CREATE POLICY "thmbs_storage_insert_own"
    ON storage.objects FOR INSERT
    TO authenticated
    WITH CHECK (
      bucket_id = 'thmbs'
      AND (storage.foldername(name))[1] = auth.uid()::text
    );

  DROP POLICY IF EXISTS "thmbs_storage_update_own" ON storage.objects;
  CREATE POLICY "thmbs_storage_update_own"
    ON storage.objects FOR UPDATE
    TO authenticated
    USING (
      bucket_id = 'thmbs'
      AND (storage.foldername(name))[1] = auth.uid()::text
    )
    WITH CHECK (
      bucket_id = 'thmbs'
      AND (storage.foldername(name))[1] = auth.uid()::text
    );

  DROP POLICY IF EXISTS "thmbs_storage_delete_own" ON storage.objects;
  CREATE POLICY "thmbs_storage_delete_own"
    ON storage.objects FOR DELETE
    TO authenticated
    USING (
      bucket_id = 'thmbs'
      AND (storage.foldername(name))[1] = auth.uid()::text
    );
END $$;
