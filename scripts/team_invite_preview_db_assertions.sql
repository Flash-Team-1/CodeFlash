-- Assertions for 027_team_invite_preview.sql, run by local-db.yml against a
-- disposable local Supabase, AFTER team_discussion_db_assertions.sql in the
-- same database. Uses its own fixture users/team (7777.../p*) so the files
-- cannot interfere. Exercises the anon preview (ok / not_found / expired /
-- revoked / exhausted / rate_limited / flag off) and that the answer leaks
-- nothing beyond the preview fields. Any failed expectation raises.

begin;

-- Fixture users: owner (inviter) and a store admin for the flag.
insert into auth.users (id, email) values
  ('77777777-7777-7777-7777-777777777771', 'powner@test.local'),
  ('77777777-7777-7777-7777-777777777772', 'padmin@test.local')
on conflict (id) do nothing;
insert into public.store_publishers (id, handle, verified, display_name) values
  ('77777777-7777-7777-7777-777777777771', 'powner', true, 'Preview Owner'),
  ('77777777-7777-7777-7777-777777777772', 'padmin', false, null)
on conflict (id) do nothing;
insert into public.store_admins (user_id) values
  ('77777777-7777-7777-7777-777777777772') on conflict do nothing;

-- Helpers: act as a signed-in user, as anon (no sub), or back as the
-- session user (postgres) for fixture surgery on invite rows.
create or replace function pg_temp.act_as(p_user uuid) returns void
language plpgsql as $$
begin
  perform set_config('request.jwt.claims',
    json_build_object('sub', p_user::text, 'role', 'authenticated')::text, true);
  perform set_config('role', 'authenticated', true);
end $$;
create or replace function pg_temp.act_anon() returns void
language plpgsql as $$
begin
  perform set_config('request.jwt.claims',
    json_build_object('role', 'anon')::text, true);
  perform set_config('role', 'anon', true);
end $$;
create or replace function pg_temp.act_postgres() returns void
language plpgsql as $$
begin
  perform set_config('request.jwt.claims', '', true);
  execute 'reset role';
end $$;

do $$
declare
  owner uuid := '77777777-7777-7777-7777-777777777771';
  admin uuid := '77777777-7777-7777-7777-777777777772';
  team uuid; invite uuid;
  tok text; tok_expired text; tok_revoked text; tok_exhausted text;
  r jsonb; i integer;
begin
  perform pg_temp.act_as(admin);
  perform public.team_admin_set_flag(true, 'beta', '{}', 100);

  -- Owner creates the team (beta) and four invite links.
  perform pg_temp.act_as(owner);
  team := (public.team_create('Preview Team', 'https://example.test/team.png',
    'beta')->>'id')::uuid;
  r := public.team_invite_link(team, 'editor', 5, 168, 'beta');
  tok := r->>'token'; invite := (r->>'inviteId')::uuid;
  tok_expired := public.team_invite_link(team, 'viewer', 1, 168, 'beta')->>'token';
  r := public.team_invite_link(team, 'viewer', 1, 168, 'beta');
  tok_revoked := r->>'token';
  perform public.team_revoke_invite((r->>'inviteId')::uuid, 'beta');
  tok_exhausted := public.team_invite_link(team, 'viewer', 1, 168, 'beta')->>'token';

  -- Fixture surgery: one link past expiry, one with its use spent.
  perform pg_temp.act_postgres();
  update public.team_invites set expires_at = now() - interval '1 hour'
   where token_hash = encode(sha256(tok_expired::bytea), 'hex');
  update public.team_invites set uses = max_uses
   where token_hash = encode(sha256(tok_exhausted::bytea), 'hex');

  -- Anon preview of the live link: exactly the preview fields, nothing more.
  perform pg_temp.act_anon();
  r := public.team_invite_preview(tok);
  if r->>'status' <> 'ok'
     or r->>'teamName' <> 'Preview Team'
     or r->>'teamPhotoUrl' <> 'https://example.test/team.png'
     or r->>'inviterLabel' <> 'Preview Owner'
     or r->>'role' <> 'editor'
     or r->'expiresAt' = 'null'::jsonb
     or not (r->>'flagEnabled')::boolean then
    raise exception 'ASSERT: anon preview mismatch: %', r;
  end if;
  if r ? 'teamId' or r ? 'inviteId' or r ? 'invitedBy' or r ? 'members'
     or r ? 'memberCount' or r ? 'projects' or r ? 'token' then
    raise exception 'ASSERT: preview leaks beyond the card fields: %', r;
  end if;

  -- Wrong / empty tokens learn only not_found (and no team data).
  r := public.team_invite_preview('000000000000000000000000000000000000000000000000');
  if r->>'status' <> 'not_found' or r->'teamName' <> 'null'::jsonb
     or r->'inviterLabel' <> 'null'::jsonb then
    raise exception 'ASSERT: wrong token must be not_found: %', r;
  end if;
  if public.team_invite_preview(null)->>'status' <> 'not_found' then
    raise exception 'ASSERT: null token must be not_found';
  end if;

  -- Terminal states are reported, still with the card fields.
  if public.team_invite_preview(tok_expired)->>'status' <> 'expired' then
    raise exception 'ASSERT: past-expiry link must preview expired';
  end if;
  if public.team_invite_preview(tok_revoked)->>'status' <> 'revoked' then
    raise exception 'ASSERT: revoked link must preview revoked';
  end if;
  if public.team_invite_preview(tok_exhausted)->>'status' <> 'exhausted' then
    raise exception 'ASSERT: spent link must preview exhausted';
  end if;

  -- Flag off: the preview still answers, flagEnabled false, so the page can
  -- say the feature is unavailable instead of pretending the link is bad.
  perform pg_temp.act_as(admin);
  perform public.team_admin_set_flag(false, 'beta', '{}', 100);
  perform pg_temp.act_anon();
  r := public.team_invite_preview(tok);
  if r->>'status' <> 'ok' or (r->>'flagEnabled')::boolean then
    raise exception 'ASSERT: flag-off preview mismatch: %', r;
  end if;
  perform pg_temp.act_as(admin);
  perform public.team_admin_set_flag(true, 'beta', '{}', 100);

  -- Rate limit: >60 previews of the same token within the hour. (A handful
  -- were already spent above; 65 more must cross the line.)
  perform pg_temp.act_anon();
  for i in 1..65 loop
    r := public.team_invite_preview(tok);
  end loop;
  if r->>'status' <> 'rate_limited' or r->'teamName' <> 'null'::jsonb then
    raise exception 'ASSERT: preview flood must be rate_limited: %', r;
  end if;
  -- A different token is unaffected by the first token's budget.
  if public.team_invite_preview(tok_revoked)->>'status' <> 'revoked' then
    raise exception 'ASSERT: rate limit must be per-token';
  end if;

  -- The hits table itself is not readable by anon.
  begin
    perform count(*) from public.team_invite_preview_hits;
    raise exception 'ASSERT: anon must not read preview hits';
  exception when insufficient_privilege then null;
  end;

  raise notice 'team_invite_preview assertions passed';
end $$;

rollback;
