import { createClient } from "npm:@supabase/supabase-js@2.120.0";
import { corsHeaders, fail, json, env } from "../_shared/http.ts";

const admin = createClient(env("SUPABASE_URL"), env("SUPABASE_SERVICE_ROLE_KEY"), {
  auth: { persistSession: false },
});

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return fail("method_not_allowed", 405);

  try {
    const body = await req.json().catch(() => null);
    if (!body || typeof body !== "object" || Array.isArray(body)) return fail("invalid_payload");

    const type = String(body.event_type ?? "");
    const projectId = body.project_id == null ? null : String(body.project_id).trim().slice(0, 160);
    const eventKey = String(body.event_key ?? "");
    const fingerprint = String(body.install_fingerprint ?? "");

    if (!UUID.test(eventKey)) return fail("invalid_event_key");
    if (!["profile_view", "project_view", "download"].includes(type)) return fail("invalid_event_type");
    if (fingerprint.length < 16 || fingerprint.length > 256) return fail("invalid_install_fingerprint");
    if ((type === "profile_view" && projectId !== null) || (type !== "profile_view" && !projectId)) {
      return fail("invalid_project_id");
    }

    // Resolve the publisher from canonical Store ownership. Never attribute an event to the
    // viewer's account or trust a publisher_id supplied by the client.
    let publisherId: string | null = null;
    if (type === "profile_view") {
      const requestedPublisher = String(body.publisher_id ?? "");
      if (!UUID.test(requestedPublisher)) return fail("invalid_publisher_id");
      const { data, error } = await admin.from("store_publishers")
        .select("id").eq("id", requestedPublisher).eq("banned", false).maybeSingle();
      if (error) return fail("publisher_profile_unavailable", 503);
      publisherId = data?.id ?? null;
    } else {
      const isUuid = UUID.test(projectId!);
      const query = admin.from("store_items").select("publisher_id")
        .eq("status", "approved").is("removed_at", null).is("owner_hidden_at", null).eq("archived", false);
      const { data, error } = isUuid
        ? await query.eq("id", projectId!).maybeSingle()
        : await query.eq("slug", projectId!).maybeSingle();
      if (error) return fail("project_lookup_failed", 503);
      publisherId = data?.publisher_id ?? null;
    }
    if (!publisherId) return fail("analytics_target_not_found", 404);

    const { data, error } = await admin.rpc("cf_record_publisher_analytics_event", {
      p_publisher_id: publisherId,
      p_event_key: eventKey,
      p_event_type: type,
      p_project_id: projectId,
      p_install_fingerprint: fingerprint,
    });
    if (error) {
      if (error.message?.includes("rate_limit")) return fail("analytics_rate_limited", 429);
      return fail("analytics_event_rejected", 422);
    }
    return json({ accepted: true, inserted: data === true }, 202);
  } catch {
    return fail("invalid_request", 400);
  }
});
