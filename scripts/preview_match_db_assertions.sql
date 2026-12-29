-- Local-database assertions for 023_preview_match.sql + 024_plugin_catalog_changelog.sql.
-- Run by .github/workflows/local-db.yml against the disposable local Supabase
-- after `supabase db reset --local`. Schema shape only: behaviour that needs
-- two signed-in users is exercised through the RPCs in review, not here.
do $$
declare
  t text;
  fn text;
begin
  foreach t in array array[
    'preview_match_ratings', 'preview_match_recordings', 'preview_matches',
    'preview_match_queue', 'preview_match_friend_codes'
  ] loop
    if to_regclass('public.' || t) is null then
      raise exception 'table % is missing', t;
    end if;
    if not exists (
      select 1 from pg_class c join pg_namespace n on n.oid = c.relnamespace
      where n.nspname = 'public' and c.relname = t and c.relrowsecurity
    ) then
      raise exception 'row-level security is not enabled on %', t;
    end if;
    if has_table_privilege('anon', 'public.' || t, 'select,insert,update,delete') then
      raise exception 'anon can reach % directly', t;
    end if;
    if has_table_privilege('authenticated', 'public.' || t, 'insert,update,delete') then
      raise exception 'authenticated can write % directly; RPCs must be the only write path', t;
    end if;
  end loop;

  foreach fn in array array[
    'public.preview_match_me()',
    'public.preview_match_enqueue(integer)',
    'public.preview_match_poll()',
    'public.preview_match_start_ghost(integer)',
    'public.preview_match_cancel_queue()',
    'public.preview_match_create_friend()',
    'public.preview_match_join_friend(text)',
    'public.preview_match_state(uuid)',
    'public.preview_match_progress(uuid,numeric)',
    'public.preview_match_finish(uuid,numeric,jsonb)',
    'public.preview_match_rematch(uuid,integer)',
    'public.preview_match_leave(uuid)'
  ] loop
    if to_regprocedure(fn) is null then
      raise exception 'RPC % is missing', fn;
    end if;
    if has_function_privilege('anon', fn, 'execute') then
      raise exception 'anon can execute %; sign-in must be required', fn;
    end if;
    if not has_function_privilege('authenticated', fn, 'execute') then
      raise exception 'authenticated cannot execute %', fn;
    end if;
  end loop;

  -- Helpers must not be client-callable: they finish matches and move ratings.
  foreach fn in array array[
    'public.preview_match_apply_finish(uuid,uuid,text)',
    'public.preview_match_settle(uuid)',
    'public.preview_match_ensure_rating(uuid)'
  ] loop
    if has_function_privilege('authenticated', fn, 'execute') then
      raise exception 'authenticated can execute helper %', fn;
    end if;
  end loop;

  -- The 25 target screens, split 9/8/8 across the three difficulties.
  if array_length(public.preview_match_targets(1), 1) <> 9
     or array_length(public.preview_match_targets(2), 1) <> 8
     or array_length(public.preview_match_targets(3), 1) <> 8 then
    raise exception 'preview match target lists are not 9/8/8';
  end if;

  -- Anti-cheat bounds the RPCs rely on.
  if public.preview_match_min_finish_ms(1) < 10000
     or public.preview_match_samples_ok('[{"t":0,"pct":0}]'::jsonb, 96, 60000)
     or not public.preview_match_samples_ok(
          '[{"t":0,"pct":0},{"t":30000,"pct":96}]'::jsonb, 96, 60000) then
    raise exception 'preview match anti-cheat bounds are wrong';
  end if;

  if not exists (
    select 1 from information_schema.columns
    where table_schema = 'public' and table_name = 'plugin_catalog'
      and column_name = 'changelog'
  ) then
    raise exception 'plugin_catalog.changelog is missing';
  end if;

  raise notice 'Preview Match local database assertions passed.';
end $$;
