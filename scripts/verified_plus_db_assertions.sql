do $$
declare
 required text[] := array[
 'cf_verification_requests','cf_publisher_entitlements','cf_publisher_profiles','cf_publisher_featured_items',
 'cf_publisher_announcements','cf_publisher_teams','cf_publisher_team_members','cf_publisher_team_projects',
 'cf_github_connections','cf_publisher_api_keys','cf_project_ownership_claims','cf_verified_collections',
 'cf_verified_collection_items','cf_exclusive_posts','cf_github_oauth_states','cf_github_oauth_grants',
 'cf_github_release_snapshots','cf_publisher_team_audit','cf_project_ownership_transfers',
 'cf_publisher_analytics_events','cf_publisher_analytics_ingest_limits'
 ];
 t text;
begin
 foreach t in array required loop
  if to_regclass('public.' || t) is null then raise exception 'Verified+ table missing: %', t; end if;
 end loop;
 for t in select tablename from pg_tables where schemaname = 'public' and tablename like 'cf_%' loop
  if not (select relrowsecurity from pg_class where oid = format('public.%I', t)::regclass) then
   raise exception 'RLS is not enabled on Verified+ table %', t;
  end if;
 end loop;
 if not (select relrowsecurity from pg_class where oid='public.cf_publisher_api_keys'::regclass) then raise exception 'RLS missing on API keys'; end if;
 if not (select relrowsecurity from pg_class where oid='public.cf_github_oauth_grants'::regclass) then raise exception 'RLS missing on OAuth grants'; end if;
 if has_table_privilege('anon','public.cf_github_oauth_grants','SELECT') then raise exception 'anon can read OAuth grants'; end if;
 if has_table_privilege('authenticated','public.cf_publisher_api_keys','INSERT') then raise exception 'authenticated can insert API keys directly'; end if;
 if has_function_privilege('authenticated','public.cf_get_publisher_analytics_for_api(uuid,timestamp with time zone,timestamp with time zone)','EXECUTE') then raise exception 'authenticated can call service-only analytics RPC'; end if;
 if has_function_privilege('anon','public.cf_admin_grant_entitlement(uuid,text,timestamp with time zone)','EXECUTE') then raise exception 'anon can execute Verified+ admin entitlement RPC'; end if;
 if has_function_privilege('anon','public.cf_set_team_member_role(uuid,uuid,text)','EXECUTE') then raise exception 'anon can execute team role RPC'; end if;
 if has_function_privilege('anon','public.cf_validate_publisher_api_key(text,text)','EXECUTE') then raise exception 'anon can validate API keys'; end if;
 if not has_function_privilege('service_role','public.cf_get_publisher_analytics_for_api(uuid,timestamp with time zone,timestamp with time zone)','EXECUTE') then raise exception 'service_role cannot call analytics RPC'; end if;
 if has_function_privilege('anon','public.cf_service_has_publisher_entitlement(uuid,text)','EXECUTE') then raise exception 'anon can call service entitlement helper'; end if;
 if has_function_privilege('authenticated','public.cf_service_has_publisher_entitlement(uuid,text)','EXECUTE') then raise exception 'authenticated can call service entitlement helper'; end if;
 if not has_function_privilege('service_role','public.cf_service_has_publisher_entitlement(uuid,text)','EXECUTE') then raise exception 'service_role cannot call service entitlement helper'; end if;
 if not has_function_privilege('service_role','public.cf_validate_publisher_api_key(text,text)','EXECUTE') then raise exception 'service_role cannot validate API keys'; end if;
 if not exists (select 1 from information_schema.columns where table_schema='public' and table_name='cf_github_release_snapshots' and column_name='store_item_version_id') then raise exception 'GitHub release-to-Store link column is missing'; end if;
 if not exists (select 1 from information_schema.columns where table_schema='public' and table_name='store_item_versions' and column_name='file_manifest') then raise exception 'Store submission fixture schema missing'; end if;
 raise notice 'Verified+ local database assertions passed.';
end $$;
