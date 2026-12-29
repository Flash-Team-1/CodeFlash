-- CodeFlash plugin catalog: "what's new" per plugin.
--
-- The client already reads a `changelog` column from plugin_catalog
-- (SupabasePluginDownloads.parse, shown beside an available update on the
-- Get plugins page) and treats it as optional, so rows published before the
-- column existed simply show no notes. This adds the column the client
-- expects; existing rows keep null until a publisher fills it in.
--
-- Guarded: if plugin_catalog itself is absent (a database that never had the
-- catalog migration), this is a no-op rather than a failed chain, matching
-- how the client already degrades when the list cannot load.

begin;

do $$
begin
  if to_regclass('public.plugin_catalog') is null then
    raise notice 'plugin_catalog not present; changelog column not added';
    return;
  end if;
  alter table public.plugin_catalog
    add column if not exists changelog text;
  comment on column public.plugin_catalog.changelog is
    'What changed in the catalogued version, shown beside an available update. Null when unpublished.';
end $$;

commit;
