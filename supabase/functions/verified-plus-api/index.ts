import { createClient } from "npm:@supabase/supabase-js@2.120.0";
import { corsHeaders, env, fail, json } from "../_shared/http.ts";

const supabase = createClient(env("SUPABASE_URL"), env("SUPABASE_SERVICE_ROLE_KEY"), { auth: { persistSession: false } });
const scopes: Record<string, string> = {
  "/v1/profile": "profile:read",
  "/v1/analytics": "analytics:read",
  "/v1/projects": "projects:read",
  "/v1/releases": "releases:read",
};

function pagination(url: URL): { limit: number; offset: number } | null {
  const rawLimit = url.searchParams.get("limit");
  const rawOffset = url.searchParams.get("offset");
  const limit = rawLimit === null ? 50 : Number(rawLimit);
  const offset = rawOffset === null ? 0 : Number(rawOffset);
  if (!Number.isInteger(limit) || limit < 1 || limit > 100 ||
      !Number.isInteger(offset) || offset < 0 || offset > 10000) return null;
  return { limit, offset };
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "GET") return fail("method_not_allowed", 405);
  const url = new URL(req.url);
  const requiredScope = scopes[url.pathname];
  if (!requiredScope) return fail("route_not_found", 404);
  const authorization = req.headers.get("authorization") ?? "";
  const secret = authorization.startsWith("Bearer ") ? authorization.slice(7).trim() : (req.headers.get("x-api-key") ?? "").trim();
  if (!secret || secret.length > 256) return fail("invalid_api_key", 401);

  const { data: identity, error: validationError } = await supabase.rpc("cf_validate_publisher_api_key", {
    p_secret: secret,
    p_required_scope: requiredScope,
  });
  if (validationError || !Array.isArray(identity) || !identity[0]?.user_id) return fail("invalid_api_key_or_scope", 401);
  const ownerId = identity[0].user_id as string;

  if (url.pathname === "/v1/profile") {
    const { data, error } = await supabase.from("cf_publisher_profiles")
      .select("user_id,banner_url,theme_key,portfolio_slug,portfolio_visible,bio,skills,external_links,updated_at")
      .eq("user_id", ownerId).maybeSingle();
    if (error) return fail("profile_unavailable", 503);
    return json({ profile: data });
  }

  if (url.pathname === "/v1/analytics") {
    const start = url.searchParams.get("start");
    const end = url.searchParams.get("end");
    const from = start ? new Date(start) : new Date(Date.now() - 30 * 86400000);
    const to = end ? new Date(end) : new Date();
    if (!Number.isFinite(from.getTime()) || !Number.isFinite(to.getTime()) || from >= to || to.getTime() > Date.now() + 300000 || from.getTime() < Date.now() - 2 * 365 * 86400000) return fail("invalid_period");
    const { data, error } = await supabase.rpc("cf_get_publisher_analytics_for_api", {
      p_publisher_id: ownerId,
      p_start: from.toISOString(),
      p_end: to.toISOString(),
    });
    if (error) return fail("analytics_unavailable", 503);
    return json({
      start: from.toISOString(),
      end: to.toISOString(),
      metrics: (data ?? []).map((row: { event_type: string; event_count: number; unique_installers: number }) => ({
        event_type: row.event_type,
        event_count: row.event_count,
        unique_installers: row.unique_installers,
      })),
    });
  }

  // These read routes are explicitly scoped to the API key owner. Never return storage paths,
  // signed URLs, moderation notes, or another publisher's records.
  if (url.pathname === "/v1/projects") {
    const page = pagination(url);
    if (!page) return fail("invalid_pagination");
    const { data, error } = await supabase.from("store_items")
      .select("id,slug,kind,title,summary,description,category,language,tags,highlights,featured,status,installs,created_at,updated_at,published_at")
      .eq("publisher_id", ownerId)
      .is("removed_at", null)
      .order("updated_at", { ascending: false })
      .range(page.offset, page.offset + page.limit - 1);
    if (error) return fail("projects_unavailable", 503);
    const projects = data ?? [];
    return json({ projects, page: { limit: page.limit, offset: page.offset, has_more: projects.length === page.limit } });
  }

  if (url.pathname === "/v1/releases") {
    const page = pagination(url);
    if (!page) return fail("invalid_pagination");
    const { data, error } = await supabase.from("store_item_versions")
      .select("id,item_id,version,version_code,size_bytes,sha256,file_count,changelog,min_app_build,status,created_at,reviewed_at,store_items!inner(id,slug,title)")
      .eq("store_items.publisher_id", ownerId)
      .order("created_at", { ascending: false })
      .range(page.offset, page.offset + page.limit - 1);
    if (error) return fail("releases_unavailable", 503);
    const releases = data ?? [];
    return json({ releases, page: { limit: page.limit, offset: page.offset, has_more: releases.length === page.limit } });
  }

  return fail("route_not_found", 404);
});
