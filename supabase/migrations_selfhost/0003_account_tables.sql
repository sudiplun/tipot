CREATE TABLE IF NOT EXISTS public.plans (
  id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  rc_id      TEXT UNIQUE,
  user_id    UUID REFERENCES auth.users(id) ON DELETE SET NULL,
  b2_limit   BIGINT NOT NULL DEFAULT 0,
  expires_at BIGINT NOT NULL DEFAULT 0,
  devices    INTEGER NOT NULL DEFAULT 1
);

CREATE INDEX IF NOT EXISTS idx_plans_user_expires
  ON public.plans (user_id, expires_at DESC);

GRANT ALL ON public.plans TO service_role;
GRANT SELECT ON public.plans TO authenticated;
GRANT USAGE, SELECT ON SEQUENCE public.plans_id_seq TO service_role;

ALTER TABLE public.plans ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "plans_select_own" ON public.plans;
CREATE POLICY "plans_select_own"
  ON public.plans FOR SELECT
  TO authenticated
  USING (user_id = auth.uid());

CREATE TABLE IF NOT EXISTS public.keys (
  id       UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  cipher   TEXT NOT NULL,
  nonce    TEXT NOT NULL,
  salt     TEXT
);

GRANT ALL ON public.keys TO service_role;
GRANT SELECT, INSERT, UPDATE ON public.keys TO authenticated;

ALTER TABLE public.keys ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "keys_select_own" ON public.keys;
CREATE POLICY "keys_select_own"
  ON public.keys FOR SELECT
  TO authenticated
  USING (id = auth.uid());

DROP POLICY IF EXISTS "keys_insert_own" ON public.keys;
CREATE POLICY "keys_insert_own"
  ON public.keys FOR INSERT
  TO authenticated
  WITH CHECK (id = auth.uid());

DROP POLICY IF EXISTS "keys_update_own" ON public.keys;
CREATE POLICY "keys_update_own"
  ON public.keys FOR UPDATE
  TO authenticated
  USING (id = auth.uid())
  WITH CHECK (id = auth.uid());

CREATE TABLE IF NOT EXISTS public.devices (
  id       TEXT PRIMARY KEY,
  user_id  UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  title    TEXT,
  fcm_id   TEXT,
  last_at  BIGINT,
  status   INTEGER NOT NULL DEFAULT 1
);

CREATE INDEX IF NOT EXISTS idx_devices_user_status
  ON public.devices (user_id, status);

GRANT ALL ON public.devices TO service_role;
GRANT SELECT ON public.devices TO authenticated;

ALTER TABLE public.devices ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "devices_select_own" ON public.devices;
CREATE POLICY "devices_select_own"
  ON public.devices FOR SELECT
  TO authenticated
  USING (user_id = auth.uid());

CREATE TABLE IF NOT EXISTS public.profiles (
  id         UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  email      TEXT,
  username   TEXT,
  url        TEXT,
  thumbnail  TEXT,
  type       INTEGER,
  updated_at BIGINT NOT NULL DEFAULT (extract(epoch from now()) * 1000)::BIGINT,
  at         BIGINT
);

GRANT ALL ON public.profiles TO service_role;
GRANT SELECT, UPDATE ON public.profiles TO authenticated;

ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "profiles_select_own" ON public.profiles;
CREATE POLICY "profiles_select_own"
  ON public.profiles FOR SELECT
  TO authenticated
  USING (id = auth.uid());

DROP POLICY IF EXISTS "profiles_update_own" ON public.profiles;
CREATE POLICY "profiles_update_own"
  ON public.profiles FOR UPDATE
  TO authenticated
  USING (id = auth.uid())
  WITH CHECK (id = auth.uid());

CREATE TABLE IF NOT EXISTS public.storage (
  id      UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  b2_size BIGINT NOT NULL DEFAULT 0
);

GRANT ALL ON public.storage TO service_role;
GRANT SELECT ON public.storage TO authenticated;

ALTER TABLE public.storage ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "storage_select_own" ON public.storage;
CREATE POLICY "storage_select_own"
  ON public.storage FOR SELECT
  TO authenticated
  USING (id = auth.uid());
