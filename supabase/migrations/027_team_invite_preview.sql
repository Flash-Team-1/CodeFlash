-- CodeFlash team invite web preview.
--
-- NOT APPLIED LIVE by this change (022-026 are likewise pending): this file
-- is the migration to apply to the CodeFlash Supabase project
-- (jbfzbfwrljsmaflkelfv) when the owner says so. Depends on
-- 025_team_collaboration.sql (teams, team_invites, team_feature_flags,
-- store_publishers.display_name).
--
-- The shared invite link is now
-- https://flash.deltadev.me/codeflash/team/invite/{token}. That page (and
-- any chat unfurler) needs to show what the link is before the visitor has
-- the app or an account, so team_invite_preview is callable by anon. It
-- returns the MINIMUM a preview card needs and nothing else: status, team
-- name/photo, who invited (display label only), the role on offer, expiry,
-- and whether the team_collaboration flag is enabled at all. No team id,
-- no member list/count, no project names, no code, no inviter id/email.
-- Holding the (192-bit, hash-stored) token is the credential, exactly as
-- with team_accept_link; a wrong token learns only 'not_found'.
--
-- Rate limit: anon calls carry no IP the database can see, so hits are
-- counted per token HASH in a rolling one-hour window; over 60/hour for
-- the same token answers 'rate_limited'. Only tokens that exist are
-- counted (a random-token flood cannot grow the table, and the token
-- entropy is what stops enumeration). Trade-off, stated plainly: someone
-- holding a valid link can exhaust that link's preview budget for an hour
-- -- the invite itself still accepts normally in the app.

begin;

create table if not exists public.team_invite_preview_hits (
  token_hash text primary key,
  window_start timestamptz not null default now(),
  hits integer not null default 0
);
create index if not exists team_invite_preview_hits_window_idx
  on public.team_invite_preview_hits (window_start);

-- Only the SECURITY DEFINER function below touches this table.
alter table public.team_invite_preview_hits enable row level security;
revoke all on public.team_invite_preview_hits from anon, authenticated;

create or replace function public.team_invite_preview(p_token text)
returns jsonb
language plpgsql security definer set search_path = public, extensions, pg_temp
as $$
declare
  v_hash text := encode(digest(coalesce(p_token, ''), 'sha256'), 'hex');
  inv public.team_invites%rowtype;
  v_flag boolean;
  v_hits integer;
  v_status text;
  v_team_name text;
  v_team_photo text;
  v_inviter text;
begin
  select coalesce(enabled, false) into v_flag
    from public.team_feature_flags where key = 'team_collaboration';
  v_flag := coalesce(v_flag, false);

  select * into inv from public.team_invites where token_hash = v_hash;
  if not found then
    return jsonb_build_object(
      'status', 'not_found', 'teamName', null, 'teamPhotoUrl', null,
      'inviterLabel', null, 'role', null, 'expiresAt', null,
      'flagEnabled', v_flag);
  end if;

  -- Rolling-window counter for this token (see header). Stale windows are
  -- pruned opportunistically so the table cannot grow without bound.
  delete from public.team_invite_preview_hits
   where window_start < now() - interval '1 day';
  insert into public.team_invite_preview_hits (token_hash, window_start, hits)
  values (v_hash, now(), 1)
  on conflict (token_hash) do update set
    window_start = case when public.team_invite_preview_hits.window_start
                             < now() - interval '1 hour'
                        then now()
                        else public.team_invite_preview_hits.window_start end,
    hits = case when public.team_invite_preview_hits.window_start
                     < now() - interval '1 hour'
                then 1
                else public.team_invite_preview_hits.hits + 1 end
  returning hits into v_hits;
  if v_hits > 60 then
    return jsonb_build_object(
      'status', 'rate_limited', 'teamName', null, 'teamPhotoUrl', null,
      'inviterLabel', null, 'role', null, 'expiresAt', null,
      'flagEnabled', v_flag);
  end if;

  v_status := case
    when inv.status = 'revoked' or inv.status = 'declined' then 'revoked'
    when inv.status = 'expired' or inv.expires_at <= now() then 'expired'
    when inv.status = 'accepted' or inv.uses >= inv.max_uses then 'exhausted'
    else 'ok' end;

  select t.name, t.photo_url into v_team_name, v_team_photo
    from public.teams t where t.id = inv.team_id;
  -- Label only: display name, else handle, else a generic label. Never the
  -- inviter's id or email.
  select coalesce(nullif(trim(sp.display_name), ''), sp.handle)
    into v_inviter
    from public.store_publishers sp where sp.id = inv.invited_by;

  return jsonb_build_object(
    'status', v_status,
    'teamName', v_team_name,
    'teamPhotoUrl', v_team_photo,
    'inviterLabel', coalesce(v_inviter, 'A CodeFlash user'),
    'role', inv.role,
    'expiresAt', inv.expires_at,
    'flagEnabled', v_flag);
end $$;

revoke all on function public.team_invite_preview(text) from public;
grant execute on function public.team_invite_preview(text)
  to anon, authenticated;

commit;
