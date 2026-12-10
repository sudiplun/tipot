import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { getUserPlanStatus } from "../_shared/supabase.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

Deno.serve(async (req) => {
  if (req.method !== "POST") {
    return new Response(JSON.stringify({ error: "Method not allowed" }), {
      status: 405,
    });
  }
  try {
    const authorization = req.headers.get("Authorization") ?? "";
    const headerDeviceId = req.headers.get("deviceId") ?? "";
    const plan = await getUserPlanStatus(authorization, 0, headerDeviceId);
    const { deviceId = null } = await req.json();
    const supabaseClient = createClient(
      Deno.env.get("SUPABASE_URL") ?? "",
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "",
    );
    if (headerDeviceId != "") {
      if (plan.devices > 0) {

        await supabaseClient.from("devices").delete().eq("id", headerDeviceId)
          .eq(
            "user_id",
            plan.userId,
          );
      }
    } else if (deviceId) {

      await supabaseClient.from("devices").update({ "status": 0 }).eq(
        "id",
        deviceId,
      ).eq("user_id", plan.userId);
    } else {
      return new Response(JSON.stringify({ error: "Missing deviceId" }), {
        status: 400,
      });
    }
    return new Response("", { status: 200 });
  } catch (e) {
    console.error("Error occurred:", e);

    let errorMessage = "Unknown error occurred";
    if (e instanceof Error) {
      errorMessage = e.message;
    } else if (typeof e === "string") {
      errorMessage = e;
    } else {
      try {
        errorMessage = JSON.stringify(e);
      } catch {
        errorMessage = "Failed to serialize error";
      }
    }
    return new Response(JSON.stringify({ error: errorMessage }), {
      status: 400,
    });
  }
});
