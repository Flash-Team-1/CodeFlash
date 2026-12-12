import { createClient } from "npm:@supabase/supabase-js@2.120.0";
import { bearer, env, fail, json } from "../_shared/http.ts";

const url = env("SUPABASE_URL");
const anonKey = env("SUPABASE_ANON_KEY");
const serviceKey = env("SUPABASE_SERVICE_ROLE_KEY");
const admin = createClient(url, serviceKey, { auth: { persistSession: false } });

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: { "Access-Control-Allow-Origin": Deno.env.get("CODEFLASH_APP_ORIGIN") ?? "*", "Access-Control-Allow-Headers": "authorization, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS" } });
  if (req.method !== "POST") return fail("method_not_allowed", 405);
  try {
    const token = bearer(req);
    if (!token) return fail("authentication_required", 401);
    const userClient = createClient(url, anonKey, { global: { headers: { Authorization: `Bearer ${token}` } }, auth: { persistSession: false } });
    const { data: authData, error: authError } = await userClient.auth.getUser(token);
    if (authError || !authData.user) return fail("invalid_session", 401);

    const body = await req.json();
    const type = String(body.event_type ?? "");
    const projectId = body.project_id == null ? null : String(body.project_id).slice(0, 160);
    const eventKey = String(body.event_key ?? "");
    const fingerprint = String(body.install_fingerprint ?? "");
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(eventKey)) return fail("invalid_event_key");
    if (!["profile_view", "project_view", "download"].includes(type)) return fail("invalid_event_type");
    if (fingerprint.length < 16 || fingerprint.length > 256) return fail("invalid_install_fingerprint");
    if ((type === "profile_view" && projectId !== null) || (type !== "profile_view" && !projectId)) return fail("invalid_project_id");

    const { data, error } = await admin.rpc("cf_record_publisher_analytics_event", {
      p_publisher_id: authData.user.id,
      p_event_key: eventKey,
      p_event_type: type,
      p_project_id: projectId,
      p_install_fingerprint: fingerprint,
    });
    if (error) return fail(error.message, 403);
    return json({ accepted: true, inserted: data === true }, 202);
  } catch (error) {
    return fail(error instanceof Error ? error.message : "internal_error", 500);
  }
});
