import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import {
  db,
  json,
  methodNotAllowed,
  rejectionFor,
  userIdFrom,
} from "../_shared/supabase.ts";

Deno.serve(async (req) => {
  if (req.method !== "POST") return methodNotAllowed();

  const userId = await userIdFrom(req.headers.get("Authorization") ?? "");
  if (!userId) return json({ error: "Unauthorized" }, 401);

  try {
    const { deviceId, title } = await req.json();
    if (!deviceId || !title) {
      return json({ error: "deviceId required" }, 400);
    }

    const { data, error } = await db.rpc("sync_register_device", {
      p_user_id: userId,
      p_device_id: deviceId,
      p_title: title,
    });

    if (error) return json({ error: `register: ${error.message}` }, 500);

    const rejection = rejectionFor(data?.error);
    if (rejection) return json({ error: rejection.error }, rejection.status);

    return new Response("", { status: 200 });
  } catch (error) {
    return json({ error: String(error) }, 400);
  }
});
