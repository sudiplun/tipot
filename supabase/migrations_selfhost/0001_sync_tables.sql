CREATE OR REPLACE FUNCTION public.touch_server_at()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
  NEW.server_at := now();
  RETURN NEW;
END;
$$;

CREATE TABLE IF NOT EXISTS public.category (
  id           TEXT PRIMARY KEY,
  user_id      UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  device_id    TEXT,
  updated_at   BIGINT NOT NULL DEFAULT 0,
  cipher_text  TEXT NOT NULL,
  cipher_nonce TEXT NOT NULL,
  key_cipher   TEXT NOT NULL,
  key_nonce    TEXT NOT NULL,
  server_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_category_user_server_at
  ON public.category (user_id, server_at);

GRANT SELECT, INSERT, UPDATE, DELETE ON public.category TO service_role;
GRANT SELECT ON public.category TO authenticated;

ALTER TABLE public.category ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "category_select_own" ON public.category;
CREATE POLICY "category_select_own"
  ON public.category FOR SELECT
  TO authenticated
  USING (user_id = auth.uid());

DROP TRIGGER IF EXISTS category_touch_server_at ON public.category;
CREATE TRIGGER category_touch_server_at
  BEFORE UPDATE ON public.category
  FOR EACH ROW
  EXECUTE FUNCTION public.touch_server_at();

CREATE TABLE IF NOT EXISTS public.itemgroup (
  id           TEXT PRIMARY KEY,
  user_id      UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  device_id    TEXT,
  updated_at   BIGINT NOT NULL DEFAULT 0,
  cipher_text  TEXT NOT NULL,
  cipher_nonce TEXT NOT NULL,
  key_cipher   TEXT NOT NULL,
  key_nonce    TEXT NOT NULL,
  server_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_itemgroup_user_server_at
  ON public.itemgroup (user_id, server_at);

GRANT SELECT, INSERT, UPDATE, DELETE ON public.itemgroup TO service_role;
GRANT SELECT ON public.itemgroup TO authenticated;

ALTER TABLE public.itemgroup ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "itemgroup_select_own" ON public.itemgroup;
CREATE POLICY "itemgroup_select_own"
  ON public.itemgroup FOR SELECT
  TO authenticated
  USING (user_id = auth.uid());

DROP TRIGGER IF EXISTS itemgroup_touch_server_at ON public.itemgroup;
CREATE TRIGGER itemgroup_touch_server_at
  BEFORE UPDATE ON public.itemgroup
  FOR EACH ROW
  EXECUTE FUNCTION public.touch_server_at();

CREATE TABLE IF NOT EXISTS public.item (
  id           TEXT PRIMARY KEY,
  user_id      UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  device_id    TEXT,
  updated_at   BIGINT NOT NULL DEFAULT 0,
  cipher_text  TEXT NOT NULL,
  cipher_nonce TEXT NOT NULL,
  key_cipher   TEXT NOT NULL,
  key_nonce    TEXT NOT NULL,
  server_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_item_user_server_at
  ON public.item (user_id, server_at);

GRANT SELECT, INSERT, UPDATE, DELETE ON public.item TO service_role;
GRANT SELECT ON public.item TO authenticated;

ALTER TABLE public.item ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "item_select_own" ON public.item;
CREATE POLICY "item_select_own"
  ON public.item FOR SELECT
  TO authenticated
  USING (user_id = auth.uid());

DROP TRIGGER IF EXISTS item_touch_server_at ON public.item;
CREATE TRIGGER item_touch_server_at
  BEFORE UPDATE ON public.item
  FOR EACH ROW
  EXECUTE FUNCTION public.touch_server_at();
