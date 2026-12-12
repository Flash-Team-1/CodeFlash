import { createClient } from "npm:@supabase/supabase-js@2.120.0";
import JSZip from "npm:jszip@3.10.1";
import { bearer, corsHeaders, env, fail, json, sha256 } from "../_shared/http.ts";

const url = env("SUPABASE_URL");
const anonKey = env("SUPABASE_ANON_KEY");
const serviceKey = env("SUPABASE_SERVICE_ROLE_KEY");
const admin = createClient(url, serviceKey, { auth: { persistSession: false } });
const redirectUri = Deno.env.get("GITHUB_REDIRECT_URI") ?? "";
const appReturnUrl = Deno.env.get("CODEFLASH_GITHUB_RETURN_URL") ?? "";
function oauthConfigured(): boolean {
  return Boolean(redirectUri && appReturnUrl && Deno.env.get("GITHUB_CLIENT_ID") && Deno.env.get("GITHUB_CLIENT_SECRET"));
}

async function hasEntitlement(userId: string, featureKey: string): Promise<boolean> {
  const { data, error } = await admin.from("cf_publisher_entitlements")
    .select("starts_at,expires_at,revoked_at").eq("user_id", userId).eq("feature_key", featureKey);
  if (error) return false;
  const now = Date.now();
  return (data ?? []).some((row: any) =>
    !row.revoked_at && Date.parse(row.starts_at) <= now &&
    (!row.expires_at || Date.parse(row.expires_at) > now)
  );
}

async function github(path: string, token: string, init: RequestInit = {}) {
  return await fetch(`https://api.github.com${path}`, {
    ...init,
    headers: { Accept: "application/vnd.github+json", Authorization: `Bearer ${token}`, "X-GitHub-Api-Version": "2022-11-28", ...(init.headers ?? {}) },
  });
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  try {
    const requestUrl = new URL(req.url);
    // GitHub redirects here with code/state. The one-time state is consumed atomically.
    if (req.method === "GET" && requestUrl.searchParams.has("code")) {
      if (!oauthConfigured()) return fail("github_oauth_not_configured", 503);
      const code = requestUrl.searchParams.get("code") ?? "";
      const state = requestUrl.searchParams.get("state") ?? "";
      if (!code || !state || state.length > 256) return Response.redirect(`${appReturnUrl}?github=error&reason=invalid_callback`, 303);
      const { data: userId, error: stateError } = await admin.rpc("cf_consume_github_oauth_state", { p_state_hash: await sha256(state) });
      if (stateError || !userId) return Response.redirect(`${appReturnUrl}?github=error&reason=invalid_state`, 303);
      if (!(await hasEntitlement(userId, "github_sync"))) return Response.redirect(`${appReturnUrl}?github=error&reason=entitlement_required`, 303);
      const tokenResponse = await fetch("https://github.com/login/oauth/access_token", {
        method: "POST", headers: { Accept: "application/json", "Content-Type": "application/json" },
        body: JSON.stringify({ client_id: env("GITHUB_CLIENT_ID"), client_secret: env("GITHUB_CLIENT_SECRET"), code, redirect_uri: redirectUri }),
      });
      const tokenData = await tokenResponse.json();
      if (!tokenResponse.ok || !tokenData.access_token) return Response.redirect(`${appReturnUrl}?github=error&reason=token_exchange`, 303);
      const scopes = String(tokenData.scope ?? "").split(",").filter(Boolean);
      const { error } = await admin.rpc("cf_store_github_oauth_grant", { p_user_id: userId, p_access_token: tokenData.access_token, p_scopes: scopes });
      if (error) return Response.redirect(`${appReturnUrl}?github=error&reason=secure_storage`, 303);
      return Response.redirect(`${appReturnUrl}?github=connected`, 303);
    }

    const token = bearer(req);
    if (!token) return fail("authentication_required", 401);
    const userClient = createClient(url, anonKey, { global: { headers: { Authorization: `Bearer ${token}` } }, auth: { persistSession: false } });
    const { data: authData, error: authError } = await userClient.auth.getUser(token);
    if (authError || !authData.user) return fail("invalid_session", 401);
    const userId = authData.user.id;
    const body = req.method === "POST" ? await req.json().catch(() => ({})) : {};
    const action = String(body.action ?? requestUrl.searchParams.get("action") ?? "");
    // Revocation must remain available after an entitlement expires.
    if (action !== "revoke" && !(await hasEntitlement(userId, "github_sync"))) return fail("github_sync_entitlement_required", 403);

    if (action === "start") {
      if (!oauthConfigured()) return fail("github_oauth_not_configured", 503);
      const stateBytes = crypto.getRandomValues(new Uint8Array(32));
      const state = btoa(String.fromCharCode(...stateBytes)).replaceAll("+", "-").replaceAll("/", "_").replaceAll("=", "");
      const { error } = await admin.from("cf_github_oauth_states").insert({ state_hash: await sha256(state), user_id: userId, expires_at: new Date(Date.now() + 10 * 60_000).toISOString() });
      if (error) return fail("oauth_start_failed", 503);
      const authorize = new URL("https://github.com/login/oauth/authorize");
      authorize.searchParams.set("client_id", env("GITHUB_CLIENT_ID"));
      authorize.searchParams.set("redirect_uri", redirectUri);
      authorize.searchParams.set("scope", "read:user public_repo");
      authorize.searchParams.set("state", state);
      return json({ authorization_url: authorize.toString() });
    }

    const { data: credential, error: credentialError } = await admin.rpc("cf_get_github_oauth_credential", { p_user_id: userId });
    if (credentialError || !Array.isArray(credential) || !credential[0]?.access_token) return fail("github_not_connected", 409);
    const githubToken = credential[0].access_token as string;
    const credentialRef = credential[0].credential_ref as string;

    if (action === "repositories") {
      const response = await github("/user/repos?visibility=all&affiliation=owner,collaborator,organization_member&per_page=100&sort=updated", githubToken);
      if (!response.ok) return fail("github_repository_list_failed", response.status === 401 ? 401 : 502);
      const repos = await response.json();
      return json({ repositories: repos.filter((r: any) => !r.disabled).map((r: any) => ({ id: r.id, full_name: r.full_name, private: r.private, html_url: r.html_url, default_branch: r.default_branch })) });
    }

    if (action === "connect") {
      const repositoryId = Number(body.repository_id);
      const fullName = String(body.repository_full_name ?? "");
      if (!Number.isSafeInteger(repositoryId) || repositoryId <= 0 || !/^[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+$/.test(fullName)) return fail("invalid_repository");
      const verify = await github(`/repos/${fullName}`, githubToken);
      if (!verify.ok) return fail("repository_not_accessible", 403);
      const repo = await verify.json();
      if (Number(repo.id) !== repositoryId) return fail("repository_identity_mismatch", 409);
      const { data, error } = await admin.from("cf_github_connections").upsert({
        user_id: userId, repository_id: repositoryId, repository_full_name: fullName,
        credential_ref: credentialRef, granted_scopes: credential[0].granted_scopes ?? [], status: "active",
      }, { onConflict: "user_id,repository_id" }).select("id,repository_full_name,status").single();
      if (error) return fail("repository_connection_failed", 503);
      return json({ connection: data });
    }

    if (action === "sync") {
      const connectionId = String(body.connection_id ?? "");
      const { data: connection, error: connectionError } = await admin.from("cf_github_connections")
        .select("id,repository_full_name,repository_id,credential_ref").eq("id", connectionId).eq("user_id", userId).eq("status", "active").maybeSingle();
      if (connectionError || !connection) return fail("connection_not_found", 404);
      const releaseResponse = await github(`/repos/${connection.repository_full_name}/releases?per_page=100`, githubToken);
      if (!releaseResponse.ok) return fail("github_release_sync_failed", 502);
      const releases = await releaseResponse.json();
      const rows = releases.map((r: any) => ({
        connection_id: connection.id, github_release_id: r.id, tag_name: String(r.tag_name ?? "").slice(0, 128),
        release_name: String(r.name ?? "").slice(0, 256), body: String(r.body ?? "").slice(0, 20000),
        html_url: String(r.html_url ?? ""), draft: Boolean(r.draft), prerelease: Boolean(r.prerelease),
        published_at: r.published_at ?? null, raw_metadata: { target_commitish: r.target_commitish, author_login: r.author?.login },
      }));
      if (rows.length) {
        const { error } = await admin.from("cf_github_release_snapshots").upsert(rows, { onConflict: "connection_id,github_release_id" });
        if (error) return fail("release_snapshot_save_failed", 503);
      }
      await admin.from("cf_github_connections").update({ last_synced_at: new Date().toISOString() }).eq("id", connection.id);
      return json({ imported: rows.length, requires_publisher_approval: true });
    }


    if (action === "prepare_store_submission") {
      if (!(await hasEntitlement(userId, "release_manager"))) return fail("release_manager_entitlement_required", 403);
      const connectionId = String(body.connection_id ?? "");
      const releaseId = Number(body.release_id);
      const itemSlug = String(body.item_slug ?? "").trim();
      const assetName = String(body.asset_name ?? "").trim();
      if (!connectionId || !Number.isSafeInteger(releaseId) || releaseId <= 0 ||
          !/^[a-z0-9][a-z0-9-]{1,118}[a-z0-9]$/.test(itemSlug) ||
          !assetName.toLowerCase().endsWith(".zip") || assetName.length > 240) return fail("invalid_store_handoff");
      const { data: connection, error: connectionError } = await admin.from("cf_github_connections")
        .select("id,repository_full_name").eq("id", connectionId).eq("user_id", userId).eq("status", "active").maybeSingle();
      if (connectionError || !connection) return fail("connection_not_found", 404);
      const { data: snapshot, error: snapshotError } = await admin.from("cf_github_release_snapshots")
        .select("id,approval_status,tag_name,body,store_item_version_id")
        .eq("connection_id", connectionId).eq("github_release_id", releaseId).maybeSingle();
      if (snapshotError || !snapshot) return fail("release_snapshot_not_found", 404);
      if (snapshot.approval_status !== "approved") return fail("publisher_approval_required", 409);
      if (snapshot.store_item_version_id) return fail("store_submission_already_prepared", 409);
      const { data: item, error: itemError } = await admin.from("store_items")
        .select("id,slug,publisher_id").eq("slug", itemSlug).maybeSingle();
      if (itemError || !item || item.publisher_id !== userId) return fail("store_item_not_owned", 403);
      const version = String(snapshot.tag_name ?? "").replace(/^v/i, "");
      const semver = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(version);
      if (!semver) return fail("release_tag_must_be_semver", 422);
      const versionCode = Number(semver[1]) * 1000000 + Number(semver[2]) * 1000 + Number(semver[3]);
      const releaseResponse = await github(`/repos/${connection.repository_full_name}/releases/${releaseId}`, githubToken);
      if (!releaseResponse.ok) return fail("github_release_unavailable", 502);
      const release = await releaseResponse.json();
      const asset = (release.assets ?? []).find((candidate: any) => candidate.name === assetName);
      if (!asset || Number(asset.size) <= 0 || Number(asset.size) > 50 * 1024 * 1024) return fail("zip_asset_missing_or_too_large", 422);
      const assetResponse = await fetch(`https://api.github.com/repos/${connection.repository_full_name}/releases/assets/${asset.id}`, {
        headers: { Accept: "application/octet-stream", Authorization: `Bearer ${githubToken}`, "X-GitHub-Api-Version": "2022-11-28" },
      });
      if (!assetResponse.ok) return fail("github_asset_download_failed", 502);
      const archive = new Uint8Array(await assetResponse.arrayBuffer());
      if (archive.byteLength !== Number(asset.size) || archive.byteLength > 50 * 1024 * 1024) return fail("github_asset_size_mismatch", 422);
      let zip: JSZip;
      try { zip = await JSZip.loadAsync(archive, { checkCRC32: true }); }
      catch { return fail("invalid_zip_archive", 422); }
      const manifest: Array<{ path: string; size: number }> = [];
      let expandedBytes = 0;
      for (const entry of Object.values(zip.files)) {
        if (entry.dir) continue;
        const path = entry.name.replaceAll("\\", "/");
        const segments = path.split("/");
        if (!path || path.startsWith("/") || segments.some((part) => part === ".." || part === ".") || path.includes("\0"))
          return fail("unsafe_archive_path", 422);
        const lower = path.toLowerCase();
        if (lower.endsWith(".jks") || lower.endsWith(".keystore") || lower.endsWith(".p12") ||
            lower.endsWith(".pem") || lower.endsWith("/local.properties") ||
            lower.endsWith("/keystore.properties") || lower.endsWith("/signing.properties") ||
            lower === ".env" || lower.endsWith("/.env") || lower.endsWith("/credentials.json"))
          return fail("archive_contains_signing_or_secret_material", 422);
        const contents = await entry.async("uint8array");
        expandedBytes += contents.byteLength;
        if (expandedBytes > 100 * 1024 * 1024) return fail("expanded_archive_too_large", 422);
        manifest.push({ path, size: contents.byteLength });
        if (manifest.length > 10000) return fail("archive_contains_too_many_files", 422);
      }
      if (manifest.length === 0) return fail("empty_zip_archive", 422);
      const { data: duplicate } = await admin.from("store_item_versions").select("id")
        .eq("item_id", item.id).eq("version_code", versionCode).maybeSingle();
      if (duplicate) return fail("store_version_already_exists", 409);
      const digest = await crypto.subtle.digest("SHA-256", archive);
      const sha256 = Array.from(new Uint8Array(digest)).map((b) => b.toString(16).padStart(2, "0")).join("");
      const storagePath = `${userId}/${item.slug}/${version}.zip`;
      const { error: uploadError } = await userClient.storage.from("store-uploads").upload(storagePath, archive, { contentType: "application/zip", upsert: false });
      if (uploadError) return fail("store_payload_upload_failed", 503);
      const { data: inserted, error: insertError } = await userClient.from("store_item_versions").insert({
        item_id: item.id, version, version_code: versionCode, storage_path: storagePath,
        size_bytes: archive.byteLength, sha256, file_count: manifest.length, screenshot_paths: [],
        file_manifest: manifest, status: "pending", submitter_id: userId,
        changelog: String(snapshot.body ?? "").slice(0, 20000),
      }).select("id").single();
      if (insertError || !inserted) {
        await admin.storage.from("store-uploads").remove([storagePath]);
        return fail("store_submission_insert_failed", 503);
      }
      const { error: linkError } = await admin.from("cf_github_release_snapshots").update({
        store_item_version_id: inserted.id, prepared_at: new Date().toISOString(), asset_name: assetName,
      }).eq("id", snapshot.id);
      if (linkError) {
        await admin.from("store_item_versions").delete().eq("id", inserted.id);
        await admin.storage.from("store-uploads").remove([storagePath]);
        return fail("release_snapshot_link_failed", 503);
      }
      return json({ prepared: true, pending_review: true, version_id: inserted.id, item_slug: item.slug, version });
    }

    if (action === "approve_release") {
      const connectionId = String(body.connection_id ?? "");
      const releaseId = Number(body.release_id);
      if (!connectionId || !Number.isSafeInteger(releaseId) || releaseId <= 0) return fail("invalid_release_reference");
      const { data: ownedConnection, error: ownerError } = await admin.from("cf_github_connections")
        .select("id").eq("id", connectionId).eq("user_id", userId).eq("status", "active").maybeSingle();
      if (ownerError || !ownedConnection) return fail("connection_not_found", 404);
      const { data: snapshot, error: approvalError } = await admin.from("cf_github_release_snapshots")
        .update({ approval_status: "approved", approved_by: userId, approved_at: new Date().toISOString() })
        .eq("connection_id", connectionId).eq("github_release_id", releaseId).eq("approval_status", "pending")
        .select("id,tag_name,release_name,html_url").maybeSingle();
      if (approvalError) return fail("release_approval_failed", 503);
      if (!snapshot) return fail("pending_release_not_found", 404);
      return json({ approved: true, snapshot });
    }

    if (action === "snapshots") {
      const { data: connections, error: listError } = await admin.from("cf_github_connections")
        .select("id,repository_full_name,status,last_synced_at").eq("user_id", userId).order("created_at", { ascending: false });
      if (listError) return fail("github_connections_unavailable", 503);
      const ids = (connections ?? []).map((c: any) => c.id);
      if (ids.length === 0) return json({ connections: [], snapshots: [] });
      const { data: snapshots, error: snapshotError } = await admin.from("cf_github_release_snapshots")
        .select("id,connection_id,github_release_id,tag_name,release_name,html_url,approval_status,store_item_version_id")
        .in("connection_id", ids).order("imported_at", { ascending: false }).limit(200);
      if (snapshotError) return fail("github_snapshots_unavailable", 503);
      return json({ connections, snapshots });
    }

    if (action === "revoke") {
      const { error } = await admin.rpc("cf_revoke_github_oauth", { p_user_id: userId });
      if (error) return fail("github_revoke_failed", 503);
      return json({ revoked: true });
    }

    return fail("unknown_action");
  } catch (error) {
    return fail(error instanceof Error ? error.message : "internal_error", 500);
  }
});
