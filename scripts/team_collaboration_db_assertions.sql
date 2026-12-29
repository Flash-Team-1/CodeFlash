-- Assertions for 025_team_collaboration.sql, run by local-db.yml against a
-- disposable local Supabase. Exercises the flag, roles, invites, OT conflict
-- path, kick/suspend immediacy and stats-as-counts as four real users.
-- Any failed expectation raises and fails the workflow.

begin;

-- Fixture users: owner, editor, viewer, outsider, admin.
insert into auth.users (id, email) values
  ('11111111-1111-1111-1111-111111111111', 'owner@test.local'),
  ('22222222-2222-2222-2222-222222222222', 'editor@test.local'),
  ('33333333-3333-3333-3333-333333333333', 'viewer@test.local'),
  ('44444444-4444-4444-4444-444444444444', 'outsider@test.local'),
  ('55555555-5555-5555-5555-555555555555', 'admin@test.local')
on conflict (id) do nothing;
insert into public.store_publishers (id, handle, verified) values
  ('11111111-1111-1111-1111-111111111111', 'owner1', true),
  ('22222222-2222-2222-2222-222222222222', 'editor1', false),
  ('33333333-3333-3333-3333-333333333333', 'viewer1', false),
  ('44444444-4444-4444-4444-444444444444', 'outsider1', false),
  ('55555555-5555-5555-5555-555555555555', 'admin1', true)
on conflict (id) do nothing;
insert into public.store_admins (user_id) values
  ('55555555-5555-5555-5555-555555555555') on conflict do nothing;

-- Helper: act as a user (auth.uid() reads request.jwt.claims).
create or replace function pg_temp.act_as(p_user uuid) returns void
language plpgsql as $$
begin
  perform set_config('request.jwt.claims',
    json_build_object('sub', p_user::text, 'role', 'authenticated')::text, true);
  perform set_config('role', 'authenticated', true);
end $$;

do $$
declare
  owner uuid := '11111111-1111-1111-1111-111111111111';
  editor uuid := '22222222-2222-2222-2222-222222222222';
  viewer uuid := '33333333-3333-3333-3333-333333333333';
  outsider uuid := '44444444-4444-4444-4444-444444444444';
  admin uuid := '55555555-5555-5555-5555-555555555555';
  team uuid; proj uuid; invite uuid; link_token text; r jsonb; denied boolean;
begin
  -- Default flag: beta ON, stable OFF.
  perform pg_temp.act_as(owner);
  if not (public.team_flag_state('beta')->>'allowed')::boolean then
    raise exception 'ASSERT: beta should be allowed by default';
  end if;
  if (public.team_flag_state('stable')->>'allowed')::boolean then
    raise exception 'ASSERT: stable should be denied by default';
  end if;

  -- Stable edition cannot create a team while audience=beta.
  denied := false;
  begin perform public.team_create('Nope', null, 'stable');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: stable team_create must be rejected'; end if;

  -- Owner creates team + shares project with one file (beta).
  team := (public.team_create('Alpha', null, 'beta')->>'id')::uuid;
  proj := (public.team_share_project(team, 'Demo', 'demo',
    '[{"path":"Main.kt","content":"hello"}]'::jsonb, 'beta')->>'projectId')::uuid;

  -- Invite editor + viewer by username; outsider cannot see the project.
  invite := (public.team_invite_username(team, 'editor1', 'editor', 'beta')->>'inviteId')::uuid;
  perform pg_temp.act_as(editor);
  perform public.team_respond_invite(invite, true, 'beta');
  perform pg_temp.act_as(owner);
  invite := (public.team_invite_username(team, 'viewer1', 'viewer', 'beta')->>'inviteId')::uuid;
  perform pg_temp.act_as(viewer);
  perform public.team_respond_invite(invite, true, 'beta');

  perform pg_temp.act_as(outsider);
  denied := false;
  begin perform public.team_project_snapshot(proj, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: outsider must not read private project'; end if;

  -- Viewer cannot edit, even calling the RPC directly (modified client).
  perform pg_temp.act_as(viewer);
  denied := false;
  begin perform public.team_apply_ops(proj, 'Main.kt', 0,
    '[{"r":5},{"i":"!"}]'::jsonb, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: viewer edit must be rejected server-side'; end if;
  -- But a viewer CAN comment + mention.
  perform public.team_comment_add(proj, 'Main.kt', 1, 'nice @editor1', 'beta');
  -- Notifications are RLS-visible only to their owner, so check as the editor.
  perform pg_temp.act_as(editor);
  if not exists (select 1 from public.team_notifications
                 where user_id = editor and kind = 'mention') then
    raise exception 'ASSERT: mention notification missing';
  end if;

  -- Editor edits at base 0 -> version 1. Stale base -> conflict + ops back.
  perform pg_temp.act_as(editor);
  r := public.team_apply_ops(proj, 'Main.kt', 0,
    '[{"r":5},{"i":" world"}]'::jsonb, 'beta');
  if (r->>'conflict')::boolean or (r->>'version')::bigint <> 1 then
    raise exception 'ASSERT: editor op should land at version 1: %', r;
  end if;
  r := public.team_apply_ops(proj, 'Main.kt', 0,
    '[{"i":">> "}]'::jsonb, 'beta');
  if not (r->>'conflict')::boolean or jsonb_array_length(r->'ops') <> 1 then
    raise exception 'ASSERT: stale base must conflict with intervening ops: %', r;
  end if;
  -- Transformed resubmit at base 1 lands; snapshot is the converged text.
  r := public.team_apply_ops(proj, 'Main.kt', 1,
    '[{"i":">> "}]'::jsonb, 'beta');
  perform pg_temp.act_as(viewer);
  if (public.team_project_snapshot(proj, 'beta')->'files'->0->>'content') <> '>> hello world' then
    raise exception 'ASSERT: converged snapshot mismatch';
  end if;

  -- Invite link: single use, then exhausted.
  perform pg_temp.act_as(owner);
  link_token := public.team_invite_link(team, 'viewer', 1, 24, 'beta')->>'token';
  perform pg_temp.act_as(outsider);
  perform public.team_accept_link(link_token, 'beta');
  denied := false;
  begin perform public.team_accept_link(link_token, 'beta');
  exception when others then denied := true; end;
  if not denied then raise exception 'ASSERT: exhausted link must be rejected'; end if;

  -- Kick is instant: the very next read is denied.
  perform pg_temp.act_as(owner);
  perform public.team_set_member(team, outsider, 'kick', null, 'beta');
  perform pg_temp.act_as(outsider);
  denied := false;
  begin perform public.team_project_snapshot(proj, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: kicked member must lose access instantly'; end if;

  -- Suspend blocks edits instantly; unsuspend restores.
  perform pg_temp.act_as(owner);
  perform public.team_set_member(team, editor, 'suspend', null, 'beta');
  perform pg_temp.act_as(editor);
  denied := false;
  begin perform public.team_apply_ops(proj, 'Main.kt', 2,
    '[{"i":"x"}]'::jsonb, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: suspended editor must be rejected'; end if;
  perform pg_temp.act_as(owner);
  perform public.team_set_member(team, editor, 'unsuspend', null, 'beta');

  -- Transfer ownership, then back (owner protection along the way).
  denied := false;
  begin perform public.team_set_member(team, owner, 'kick', null, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: owner cannot be kicked'; end if;
  perform public.team_set_member(team, editor, 'transfer', null, 'beta');
  perform pg_temp.act_as(editor);
  perform public.team_set_member(team, owner, 'transfer', null, 'beta');
  perform pg_temp.act_as(owner);

  -- Stats are counts only (no content keys anywhere).
  r := public.team_stats(team);
  if r ? 'content' or (r->>'members')::int < 3 then
    raise exception 'ASSERT: stats must be counts only: %', r;
  end if;

  -- Flag off: server rejects everything, data preserved; admin can re-enable.
  perform pg_temp.act_as(admin);
  perform public.team_admin_set_flag(false, 'beta', '{}', 100);
  perform pg_temp.act_as(owner);
  denied := false;
  begin perform public.team_my_teams('beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: flag off must reject team RPCs'; end if;
  -- RLS hides everything while the flag is off; check preservation as postgres.
  perform set_config('role', 'postgres', true);
  if not exists (select 1 from public.team_files where project_id = proj) then
    raise exception 'ASSERT: flag off must preserve data';
  end if;
  perform pg_temp.act_as(owner);
  -- Non-admin cannot flip the flag.
  denied := false;
  begin perform public.team_admin_set_flag(true, 'all', '{}', 100);
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: non-admin flag change must be rejected'; end if;
  -- Audience usernames + audit log.
  perform pg_temp.act_as(admin);
  perform public.team_admin_set_flag(true, 'usernames', array['owner1'], 100);
  if jsonb_array_length(public.team_admin_flag_audit(10)) < 2 then
    raise exception 'ASSERT: flag audit log missing entries';
  end if;
  perform pg_temp.act_as(owner);
  if not (public.team_flag_state('stable')->>'allowed')::boolean then
    raise exception 'ASSERT: usernames audience should allow owner1 on stable';
  end if;
  perform pg_temp.act_as(editor);
  if (public.team_flag_state('beta')->>'allowed')::boolean then
    raise exception 'ASSERT: usernames audience should deny editor1';
  end if;
  -- Restore default for any later assertions.
  perform pg_temp.act_as(admin);
  perform public.team_admin_set_flag(true, 'beta', '{}', 100);

  raise notice 'team_collaboration assertions passed';
end $$;

rollback;
