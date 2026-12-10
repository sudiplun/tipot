CREATE OR REPLACE FUNCTION public.apply_storage_usage_delta()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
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

REVOKE EXECUTE ON FUNCTION public.apply_storage_usage_delta() FROM PUBLIC;

CREATE OR REPLACE FUNCTION public.account_guard(
  p_user_id uuid,
  p_device_id text,
  p_file_size bigint,
  p_touch_device boolean
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  plan_limit bigint;
  plan_expires bigint;
  plan_devices integer;
  used bigint;
  device_ok boolean;
  now_ms bigint := (extract(epoch FROM clock_timestamp()) * 1000)::bigint;
BEGIN
  SELECT p.b2_limit, p.expires_at, p.devices
    INTO plan_limit, plan_expires, plan_devices
  FROM public.plans p
  WHERE p.user_id = p_user_id
  ORDER BY p.expires_at DESC
  LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'plan', 'devices', 0);
  END IF;

  IF plan_expires < now_ms THEN
    RETURN jsonb_build_object('error', 'expired', 'devices', plan_devices);
  END IF;

  SELECT s.b2_size INTO used FROM public.storage s WHERE s.id = p_user_id;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'storage', 'devices', plan_devices);
  END IF;

  IF p_file_size > plan_limit - used THEN
    RETURN jsonb_build_object('error', 'limit', 'devices', plan_devices);
  END IF;

  IF p_touch_device THEN
    UPDATE public.devices d
    SET last_at = now_ms
    WHERE d.id = p_device_id
      AND d.user_id = p_user_id
      AND d.status = 1
      AND (d.last_at IS NULL OR d.last_at < now_ms - 60000)
    RETURNING true INTO device_ok;

    IF device_ok IS NULL THEN
      SELECT EXISTS (
        SELECT 1 FROM public.devices d
        WHERE d.id = p_device_id AND d.user_id = p_user_id AND d.status = 1
      ) INTO device_ok;
    END IF;

    IF NOT device_ok THEN
      RETURN jsonb_build_object('error', 'device', 'devices', plan_devices);
    END IF;
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'devices', plan_devices,
    'b2_limit', plan_limit,
    'b2_size', used
  );
END;
$$;

REVOKE EXECUTE ON FUNCTION public.account_guard(uuid, text, bigint, boolean) FROM PUBLIC;

CREATE OR REPLACE FUNCTION public.sync_push(
  p_user_id uuid,
  p_device_id text,
  p_changes jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  guard jsonb;
  entry jsonb;
  entry_rows jsonb;
  entry_table text;
  affected bigint;
  pushed bigint := 0;
BEGIN
  guard := public.account_guard(p_user_id, p_device_id, 0, p_device_id <> '');

  IF guard ? 'error' THEN
    RETURN guard;
  END IF;

  FOR entry IN SELECT value FROM jsonb_array_elements(COALESCE(p_changes, '[]'::jsonb)) LOOP
    entry_rows := entry -> 'changes';

    IF entry_rows IS NULL
      OR jsonb_typeof(entry_rows) <> 'array'
      OR jsonb_array_length(entry_rows) = 0 THEN
      CONTINUE;
    END IF;

    entry_table := entry ->> 'table';

    IF entry_table IS NULL OR entry_table NOT IN ('category', 'itemgroup', 'item') THEN
      RAISE EXCEPTION 'Table not allowed: %', COALESCE(entry_table, 'null')
        USING ERRCODE = 'P0001';
    END IF;

    EXECUTE format(
      'INSERT INTO public.%I AS target
         (id, user_id, device_id, updated_at, cipher_text, cipher_nonce, key_cipher, key_nonce)
       SELECT DISTINCT ON (r ->> ''id'')
              r ->> ''id'',
              $2,
              r ->> ''device_id'',
              COALESCE((r ->> ''updated_at'')::bigint, 0),
              r ->> ''cipher_text'',
              r ->> ''cipher_nonce'',
              r ->> ''key_cipher'',
              r ->> ''key_nonce''
       FROM jsonb_array_elements($1) WITH ORDINALITY AS batch(r, ord)
       WHERE r ->> ''user_id'' = $3
       ORDER BY r ->> ''id'',
                COALESCE((r ->> ''updated_at'')::bigint, 0) DESC,
                batch.ord DESC
       ON CONFLICT (id) DO UPDATE SET
         device_id = EXCLUDED.device_id,
         updated_at = EXCLUDED.updated_at,
         cipher_text = EXCLUDED.cipher_text,
         cipher_nonce = EXCLUDED.cipher_nonce,
         key_cipher = EXCLUDED.key_cipher,
         key_nonce = EXCLUDED.key_nonce
       WHERE target.user_id = EXCLUDED.user_id
         AND target.updated_at < EXCLUDED.updated_at',
      entry_table
    ) USING entry_rows, p_user_id, p_user_id::text;

    GET DIAGNOSTICS affected = ROW_COUNT;
    pushed := pushed + affected;
  END LOOP;

  INSERT INTO public.sync_events (user_id, device_id)
  VALUES (p_user_id, p_device_id);

  RETURN jsonb_build_object('ok', true, 'pushed', pushed);
END;
$$;

REVOKE EXECUTE ON FUNCTION public.sync_push(uuid, text, jsonb) FROM PUBLIC;

CREATE OR REPLACE FUNCTION public.sync_fetch(
  p_user_id uuid,
  p_device_id text,
  p_last_at timestamptz
)
RETURNS TABLE (
  tbl text,
  id text,
  cipher_text text,
  cipher_nonce text,
  key_cipher text,
  key_nonce text
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
SET work_mem = '16MB'
AS $$
DECLARE
  guard jsonb;
BEGIN
  guard := public.account_guard(p_user_id, p_device_id, 0, p_device_id <> '');

  IF guard ? 'error' THEN
    RAISE EXCEPTION '%', guard ->> 'error' USING ERRCODE = 'PT402';
  END IF;

  RETURN QUERY
    SELECT src.tbl, src.id, src.cipher_text, src.cipher_nonce, src.key_cipher, src.key_nonce
    FROM (
      SELECT 'category'::text AS tbl, c.id, c.cipher_text, c.cipher_nonce, c.key_cipher, c.key_nonce
      FROM public.category c
      WHERE c.user_id = p_user_id
        AND c.device_id IS DISTINCT FROM p_device_id
        AND c.server_at > COALESCE(p_last_at, 'epoch'::timestamptz)
      UNION ALL
      SELECT 'itemgroup', g.id, g.cipher_text, g.cipher_nonce, g.key_cipher, g.key_nonce
      FROM public.itemgroup g
      WHERE g.user_id = p_user_id
        AND g.device_id IS DISTINCT FROM p_device_id
        AND g.server_at > COALESCE(p_last_at, 'epoch'::timestamptz)
      UNION ALL
      SELECT 'item', i.id, i.cipher_text, i.cipher_nonce, i.key_cipher, i.key_nonce
      FROM public.item i
      WHERE i.user_id = p_user_id
        AND i.device_id IS DISTINCT FROM p_device_id
        AND i.server_at > COALESCE(p_last_at, 'epoch'::timestamptz)
    ) src;
END;
$$;

REVOKE EXECUTE ON FUNCTION public.sync_fetch(uuid, text, timestamptz) FROM PUBLIC;

CREATE OR REPLACE FUNCTION public.sync_register_device(
  p_user_id uuid,
  p_device_id text,
  p_title text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  guard jsonb;
  owner_id uuid;
  active integer;
  device_limit integer;
  now_ms bigint := (extract(epoch FROM clock_timestamp()) * 1000)::bigint;
BEGIN
  guard := public.account_guard(p_user_id, NULL, 0, false);

  IF guard ? 'error' THEN
    RETURN guard;
  END IF;

  device_limit := (guard ->> 'devices')::integer;

  SELECT d.user_id INTO owner_id FROM public.devices d WHERE d.id = p_device_id;

  IF FOUND THEN
    IF owner_id = p_user_id THEN
      RETURN jsonb_build_object('ok', true);
    END IF;
    RETURN jsonb_build_object('error', 'device_taken');
  END IF;

  SELECT count(*) INTO active
  FROM public.devices d
  WHERE d.user_id = p_user_id AND d.status = 1;

  IF active >= device_limit THEN
    RETURN jsonb_build_object('error', 'device_count');
  END IF;

  INSERT INTO public.devices (id, user_id, title, last_at, status)
  VALUES (p_device_id, p_user_id, p_title, now_ms, 1);

  RETURN jsonb_build_object('ok', true);
END;
$$;

REVOKE EXECUTE ON FUNCTION public.sync_register_device(uuid, text, text) FROM PUBLIC;

CREATE OR REPLACE FUNCTION public.sync_remove_device(
  p_user_id uuid,
  p_device_id text,
  p_disable boolean
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF p_disable THEN
    UPDATE public.devices d
    SET status = 0
    WHERE d.id = p_device_id AND d.user_id = p_user_id;
  ELSE
    DELETE FROM public.devices d
    WHERE d.id = p_device_id AND d.user_id = p_user_id;
  END IF;

  RETURN jsonb_build_object('ok', true);
END;
$$;

REVOKE EXECUTE ON FUNCTION public.sync_remove_device(uuid, text, boolean) FROM PUBLIC;

GRANT EXECUTE ON FUNCTION public.account_guard(uuid, text, bigint, boolean) TO service_role;
GRANT EXECUTE ON FUNCTION public.sync_push(uuid, text, jsonb) TO service_role;
GRANT EXECUTE ON FUNCTION public.sync_fetch(uuid, text, timestamptz) TO service_role;
GRANT EXECUTE ON FUNCTION public.sync_register_device(uuid, text, text) TO service_role;
GRANT EXECUTE ON FUNCTION public.sync_remove_device(uuid, text, boolean) TO service_role;

DO $$
DECLARE
  role_name text;
  signature text;
BEGIN
  FOREACH role_name IN ARRAY ARRAY['anon', 'authenticated'] LOOP
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = role_name) THEN
      FOREACH signature IN ARRAY ARRAY[
        'public.account_guard(uuid, text, bigint, boolean)',
        'public.sync_push(uuid, text, jsonb)',
        'public.sync_fetch(uuid, text, timestamptz)',
        'public.sync_register_device(uuid, text, text)',
        'public.sync_remove_device(uuid, text, boolean)',
        'public.prune_sync_events(interval)',
        'public.apply_storage_usage_delta()'
      ] LOOP
        EXECUTE format('REVOKE EXECUTE ON FUNCTION %s FROM %I', signature, role_name);
      END LOOP;
    END IF;
  END LOOP;
END $$;

ALTER TABLE public.devices SET (fillfactor = 90);

DROP POLICY IF EXISTS "category_select_own" ON public.category;
CREATE POLICY "category_select_own"
  ON public.category FOR SELECT
  TO authenticated
  USING (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "itemgroup_select_own" ON public.itemgroup;
CREATE POLICY "itemgroup_select_own"
  ON public.itemgroup FOR SELECT
  TO authenticated
  USING (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "item_select_own" ON public.item;
CREATE POLICY "item_select_own"
  ON public.item FOR SELECT
  TO authenticated
  USING (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "files_select_own" ON public.files;
CREATE POLICY "files_select_own"
  ON public.files FOR SELECT
  TO authenticated
  USING (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "files_insert_own" ON public.files;
CREATE POLICY "files_insert_own"
  ON public.files FOR INSERT
  TO authenticated
  WITH CHECK (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "files_update_own" ON public.files;
CREATE POLICY "files_update_own"
  ON public.files FOR UPDATE
  TO authenticated
  USING (user_id = (SELECT auth.uid()))
  WITH CHECK (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "files_delete_own" ON public.files;
CREATE POLICY "files_delete_own"
  ON public.files FOR DELETE
  TO authenticated
  USING (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "thmbs_select_own" ON public.thmbs;
CREATE POLICY "thmbs_select_own"
  ON public.thmbs FOR SELECT
  TO authenticated
  USING (split_part(id, '|', 1) = (SELECT auth.uid())::text);

DROP POLICY IF EXISTS "thmbs_insert_own" ON public.thmbs;
CREATE POLICY "thmbs_insert_own"
  ON public.thmbs FOR INSERT
  TO authenticated
  WITH CHECK (split_part(id, '|', 1) = (SELECT auth.uid())::text);

DROP POLICY IF EXISTS "thmbs_update_own" ON public.thmbs;
CREATE POLICY "thmbs_update_own"
  ON public.thmbs FOR UPDATE
  TO authenticated
  USING (split_part(id, '|', 1) = (SELECT auth.uid())::text)
  WITH CHECK (split_part(id, '|', 1) = (SELECT auth.uid())::text);

DROP POLICY IF EXISTS "thmbs_delete_own" ON public.thmbs;
CREATE POLICY "thmbs_delete_own"
  ON public.thmbs FOR DELETE
  TO authenticated
  USING (split_part(id, '|', 1) = (SELECT auth.uid())::text);

DROP POLICY IF EXISTS "keys_select_own" ON public.keys;
CREATE POLICY "keys_select_own"
  ON public.keys FOR SELECT
  TO authenticated
  USING (id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "keys_insert_own" ON public.keys;
CREATE POLICY "keys_insert_own"
  ON public.keys FOR INSERT
  TO authenticated
  WITH CHECK (id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "keys_update_own" ON public.keys;
CREATE POLICY "keys_update_own"
  ON public.keys FOR UPDATE
  TO authenticated
  USING (id = (SELECT auth.uid()))
  WITH CHECK (id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "devices_select_own" ON public.devices;
CREATE POLICY "devices_select_own"
  ON public.devices FOR SELECT
  TO authenticated
  USING (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "plans_select_own" ON public.plans;
CREATE POLICY "plans_select_own"
  ON public.plans FOR SELECT
  TO authenticated
  USING (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "profiles_select_own" ON public.profiles;
CREATE POLICY "profiles_select_own"
  ON public.profiles FOR SELECT
  TO authenticated
  USING (id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "profiles_update_own" ON public.profiles;
CREATE POLICY "profiles_update_own"
  ON public.profiles FOR UPDATE
  TO authenticated
  USING (id = (SELECT auth.uid()))
  WITH CHECK (id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "storage_select_own" ON public.storage;
CREATE POLICY "storage_select_own"
  ON public.storage FOR SELECT
  TO authenticated
  USING (id = (SELECT auth.uid()));

DROP POLICY IF EXISTS "sync_events_select_own" ON public.sync_events;
CREATE POLICY "sync_events_select_own"
  ON public.sync_events FOR SELECT
  TO authenticated
  USING (user_id = (SELECT auth.uid()));

CREATE INDEX IF NOT EXISTS idx_sync_events_created_at
  ON public.sync_events (created_at);

CREATE OR REPLACE FUNCTION public.prune_sync_events(p_interval interval)
RETURNS bigint
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  removed bigint;
BEGIN
  DELETE FROM public.sync_events
  WHERE created_at < now() - p_interval;

  GET DIAGNOSTICS removed = ROW_COUNT;
  RETURN removed;
END;
$$;

REVOKE EXECUTE ON FUNCTION public.prune_sync_events(interval) FROM PUBLIC;

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'pg_cron') THEN
    BEGIN
      CREATE EXTENSION pg_cron WITH SCHEMA extensions;
    EXCEPTION WHEN OTHERS THEN
      RAISE NOTICE 'pg_cron unavailable, sync_events pruning not scheduled';
    END;
  END IF;
END $$;

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'pg_cron') THEN
    BEGIN
      IF EXISTS (SELECT 1 FROM cron.job WHERE jobname = 'prune_sync_events') THEN
        PERFORM cron.unschedule('prune_sync_events');
      END IF;
      PERFORM cron.schedule(
        'prune_sync_events',
        '17 * * * *',
        $cron$SELECT public.prune_sync_events(interval '2 days')$cron$
      );
    EXCEPTION WHEN OTHERS THEN
      RAISE NOTICE 'prune_sync_events could not be scheduled';
    END;
  END IF;
END $$;
