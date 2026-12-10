import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import {
  db,
  json,
  methodNotAllowed,
  rejectionFor,
  userIdFrom,
} from "../_shared/supabase.ts";

const tables = new Set(["category", "itemgroup", "item"]);

Deno.serve(async (req) => {
  if (req.method !== "POST") return methodNotAllowed();

  const userId = await userIdFrom(req.headers.get("Authorization") ?? "");
  if (!userId) return json({ error: "Unauthorized" }, 401);

  const deviceId = req.headers.get("deviceId") ?? "";

  try {
    const { allChanges } = await req.json();
    const batches = Array.isArray(allChanges) ? allChanges : [];

    for (const entry of batches) {
      if (!tables.has(entry.table)) {
        return json({ error: `Table not allowed: ${entry.table}` }, 400);
      }
      for (const change of entry.changes ?? []) {
        if (change.user_id !== userId) {
          return json({ error: "user_id mismatch" }, 403);
        }
      }
    }

    const { data, error } = await db.rpc("sync_push", {
      p_user_id: userId,
      p_device_id: deviceId,
      p_changes: batches,
    });

    if (error) return json({ error: `push: ${error.message}` }, 500);

    const rejection = rejectionFor(data?.error);
    if (rejection) return json({ error: rejection.error }, rejection.status);

    return new Response("", { status: 200 });
  } catch (error) {
    return json({ error: String(error) }, 400);
  }
});
