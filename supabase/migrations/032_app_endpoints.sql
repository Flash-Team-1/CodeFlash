-- 032: CodeFlash-owned published endpoints (app_endpoints RPC).
--
-- The client (SupabaseAiCreditsService.mcpRelayUrl) has always asked the
-- backend for the MCP relay address via POST /rest/v1/rpc/app_endpoints,
-- expecting {"mcp_relay": "https://..."}, but the function never existed on
-- the CodeFlash project, so no relay address was ever published and the
-- client fell back to deriving a host name from the AI proxy's. That
-- derivation is removed in the same round: the relay address now comes only
-- from here (or a local developer override), and until the owner deploys a
-- CodeFlash relay server and writes its https URL into app_endpoint_config,
-- mcp_relay is null and the relay simply stays unavailable. No fake or
-- borrowed (upstream) relay URL is seeded.
--
-- ai_proxy is seeded with CodeFlash's own proxy (the smooth-function edge
-- function on this project, the same default the Android build ships) so the
-- owner can move the proxy later without a release. The client does not read
-- it yet; publishing it now keeps one owner-controlled source of truth.
--
-- Trust model: app_endpoint_config is owner-controlled only. RLS is on with
-- no policies for anon/authenticated and table privileges are revoked from
-- both, so clients cannot read or write it directly; the only read path is
-- app_endpoints(), which returns each URL only when it is a plain https
-- root (same shape the client accepts) and null otherwise. Writes happen
-- through the dashboard / service role by the project owner.

begin;

create table if not exists public.app_endpoint_config (
  key        text primary key check (key in ('mcp_relay', 'ai_proxy')),
  url        text check (
               url is null
               or url ~ '^https://[A-Za-z0-9.-]+(:[0-9]{1,5})?(/[A-Za-z0-9._~-]+)*$'
             ),
  updated_at timestamptz not null default now()
);

comment on table public.app_endpoint_config is
  'Owner-controlled CodeFlash endpoint URLs published to clients via app_endpoints(). Null = not deployed; clients must treat it as unavailable, never guess a host.';
comment on column public.app_endpoint_config.url is
  'Plain https root (no query/fragment), or null when the endpoint is not deployed yet.';

alter table public.app_endpoint_config enable row level security;
revoke all on table public.app_endpoint_config from anon, authenticated;

-- Seed both keys so the owner edits rows instead of inventing them.
-- mcp_relay stays null until a CodeFlash relay server exists.
insert into public.app_endpoint_config (key, url) values
  ('mcp_relay', null),
  ('ai_proxy', 'https://jbfzbfwrljsmaflkelfv.supabase.co/functions/v1/smooth-function')
on conflict (key) do nothing;

create or replace function public.app_endpoints()
returns jsonb
language sql
stable
security definer
set search_path = public, pg_temp
as $$
  select jsonb_build_object(
    'mcp_relay', (select url from public.app_endpoint_config
                   where key = 'mcp_relay'
                     and url ~ '^https://[A-Za-z0-9.-]+(:[0-9]{1,5})?(/[A-Za-z0-9._~-]+)*$'),
    'ai_proxy',  (select url from public.app_endpoint_config
                   where key = 'ai_proxy'
                     and url ~ '^https://[A-Za-z0-9.-]+(:[0-9]{1,5})?(/[A-Za-z0-9._~-]+)*$')
  );
$$;

comment on function public.app_endpoints() is
  'Published CodeFlash endpoint URLs for clients: {mcp_relay, ai_proxy}, each a plain https root or null when not deployed.';

revoke all on function public.app_endpoints() from public;
grant execute on function public.app_endpoints() to anon, authenticated;

-- Plugin catalog (ours): the one visible row had no changelog, so the daily
-- update check had nothing to show beside it. Fill honest metadata only;
-- the download/page URLs already point at CodeFlash's own releases and are
-- left untouched (no invented APK link). Guarded like 024.
do $$
begin
  if to_regclass('public.plugin_catalog') is null then
    raise notice 'plugin_catalog not present; changelog seed skipped';
    return;
  end if;
  update public.plugin_catalog
     set changelog = 'NDK (C/C++) support for CodeFlash. The current build is on the CodeFlash releases page.'
   where id = 'dev.codeassist.ndk'
     and (changelog is null or btrim(changelog) = '');
end $$;

commit;
