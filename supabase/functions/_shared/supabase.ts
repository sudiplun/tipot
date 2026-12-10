import { createClient } from "jsr:@supabase/supabase-js@2";

export const db = createClient(
  Deno.env.get("SUPABASE_URL") ?? "",
  Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "",
  { auth: { persistSession: false, autoRefreshToken: false } },
);

interface ClaimsResponse {
  data: { claims?: Record<string, unknown> } | null;
  error: unknown;
}

interface ClaimsAuth {
  getClaims?: (jwt: string) => Promise<ClaimsResponse>;
}

export interface Rejection {
  status: number;
  error: string;
}

const rejections: Record<string, Rejection> = {
  plan: { status: 400, error: "Failed to fetch plan" },
  storage: { status: 400, error: "Failed to fetch storage" },
  expired: { status: 400, error: "Plan expired" },
  limit: { status: 400, error: "Storage limit exceeded" },
  device: { status: 400, error: "device not registered" },
  device_count: { status: 400, error: "Device limit exceeded." },
  device_taken: { status: 400, error: "Registered with another user." },
};

export function rejectionFor(code: string | undefined): Rejection | null {
  if (!code) return null;
  return rejections[code] ?? { status: 400, error: "Request rejected" };
}

export function json(body: unknown, status: number): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

export function methodNotAllowed(): Response {
  return json({ error: "Method not allowed" }, 405);
}

async function userIdFromClaims(token: string): Promise<string> {
  const auth = db.auth as unknown as ClaimsAuth;
  if (!auth.getClaims) return "";
  try {
    const { data, error } = await auth.getClaims(token);
    if (error) return "";
    const sub = data?.claims?.sub;
    return typeof sub === "string" ? sub : "";
  } catch {
    return "";
  }
}

export async function userIdFrom(authorization: string): Promise<string> {
  const token = authorization.replace(/^Bearer\s+/i, "").trim();
  if (!token) return "";
  const claimsUser = await userIdFromClaims(token);
  if (claimsUser) return claimsUser;
  try {
    const { data } = await db.auth.getUser(token);
    return data?.user?.id ?? "";
  } catch {
    return "";
  }
}
