import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { db, json, methodNotAllowed, userIdFrom } from "../_shared/supabase.ts";

Deno.serve(async (req) => {
  if (req.method !== "POST") return methodNotAllowed();

  const userId = await userIdFrom(req.headers.get("Authorization") ?? "");
  if (!userId) return json({ error: "Unauthorized" }, 401);

  try {
    const headerDeviceId = req.headers.get("deviceId") ?? "";
    const { deviceId = null } = await req.json();

    const target = headerDeviceId || deviceId;
    if (!target) return json({ error: "Missing deviceId" }, 400);

    const { error } = await db.rpc("sync_remove_device", {
      p_user_id: userId,
      p_device_id: target,
      p_disable: !headerDeviceId,
    });

    if (error) return json({ error: error.message }, 400);

    return new Response("", { status: 200 });
  } catch (error) {
    return json({ error: String(error) }, 400);
  }
});
