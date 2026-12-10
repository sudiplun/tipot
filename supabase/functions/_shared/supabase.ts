import { createClient } from "jsr:@supabase/supabase-js@2";

export async function getUserPlanStatus(
  authorization: string,
  fileSize: number,
  deviceId: string,
) {
  let status = 200;
  let error = "";
  let devices = 0;
  const supabaseClient = createClient(
    Deno.env.get("SUPABASE_URL") ?? "",
    Deno.env.get("SUPABASE_ANON_KEY") ?? "",
    {
      global: {
        headers: { Authorization: authorization },
      },
    },
  );

  const userToken = authorization.replace("Bearer ", "");

  const {
    data: { user },
  } = await supabaseClient.auth.getUser(userToken);
  const userId = user?.id;

  if (!userId) {
    status = 401;
    error = "Unauthorized";
    return { status, userId, error, devices };
  }

  const adminClient = createClient(
    Deno.env.get("SUPABASE_URL") ?? "",
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "",
  );

  const { data: plan, error: planError } = await supabaseClient
    .from("plans")
    .select("b2_limit,expires_at,devices")
    .eq("user_id", userId)
    .order("expires_at", { ascending: false })
    .limit(1)
    .maybeSingle();

  if (planError || !plan) {
    status = 400;
    error = "Failed to fetch plan";
    return { status, userId, error, devices };
  }

  devices = plan.devices;

  if (plan.expires_at < new Date().getTime()) {
    status = 400;
    error = "Plan expired";
    return { status, userId, error, devices };
  }

  const { data: storage, error: storageError } = await supabaseClient
    .from("storage")
    .select("b2_size")
    .eq("id", userId)
    .single();

  if (storageError || !storage) {
    error = "Failed to fetch storage";
    status = 400;
    return { status, userId, error, devices };
  }

  if (fileSize > (plan.b2_limit - storage.b2_size)) {
    status = 400;
    error = "Storage limit exceeded";
    return { status, userId, error, devices };
  }

  if (deviceId.length > 0) {
    const now = new Date().getTime();
    const { data: device, error: deviceError } = await adminClient.from(
      "devices",
    ).update({ "last_at": now }).eq("id", deviceId).eq("user_id", userId).eq(
      "status",
      1,
    ).select("id").maybeSingle();
    if (deviceError || !device) {
      error = "device not registered";
      status = 400;
    }
  }

  return { status, userId, error, devices };
}
