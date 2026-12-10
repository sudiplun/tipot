import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import {
  db,
  json,
  methodNotAllowed,
  rejectionFor,
  userIdFrom,
} from "../_shared/supabase.ts";

interface ChangeRow {
  tbl: string;
  id: string;
  cipher_text: string;
  cipher_nonce: string;
  key_cipher: string;
  key_nonce: string;
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return methodNotAllowed();

  const userId = await userIdFrom(req.headers.get("Authorization") ?? "");
  if (!userId) return json({ error: "Unauthorized" }, 401);

  const deviceId = req.headers.get("deviceId") ?? "";

  try {
    const { lastAt } = await req.json();
    const { data, error } = await db.rpc("sync_fetch", {
      p_user_id: userId,
      p_device_id: deviceId,
      p_last_at: lastAt || null,
    });

    if (error) {
      const rejection = rejectionFor(error.message);
      if (rejection) return json({ error: rejection.error }, rejection.status);
      console.log(error);
      return json({ error: error.message }, 500);
    }

    const changes: Record<string, Array<Omit<ChangeRow, "tbl">>> = {};
    for (const row of (data ?? []) as ChangeRow[]) {
      const { tbl, ...change } = row;
      (changes[tbl] ??= []).push(change);
    }

    return json(changes, 200);
  } catch (error) {
    return json({ error: String(error) }, 400);
  }
});
