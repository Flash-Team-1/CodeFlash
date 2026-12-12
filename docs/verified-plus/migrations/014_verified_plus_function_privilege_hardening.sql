-- Verified+ migration 014: remove inherited PUBLIC/anon EXECUTE from every
-- Verified+ SECURITY DEFINER RPC. Explicit authenticated/service_role grants remain.
begin;

do $$
declare fn record;
begin
  for fn in
    select p.oid::regprocedure as signature
    from pg_proc p
    join pg_namespace n on n.oid = p.pronamespace
    where n.nspname = 'public'
      and p.proname like 'cf\_%' escape '\\'
  loop
    execute format('revoke all on function %s from public, anon', fn.signature);
  end loop;
end;
$$;

-- Helpers used by authenticated RLS policies and authenticated RPC implementations.
grant execute on function public.cf_is_team_admin(uuid,uuid) to authenticated;
grant execute on function public.cf_is_team_member(uuid,uuid) to authenticated;
grant execute on function public.cf_can_read_exclusive_post(uuid,text,text,uuid) to authenticated;
grant execute on function public.cf_has_publisher_entitlement(uuid,text) to authenticated;

commit;
