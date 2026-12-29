-- CodeFlash Preview Match (B1): two players race to rebuild the same Compose
-- screen; first to a 95% match wins. Ranked play is matched by rating, a
-- recorded real-player run ("ghost") stands in when nobody is queueing, and
-- friends play unrated rounds joined by a 6-character code.
--
-- Builds on the pre-existing CodeFlash Store schema (project
-- jbfzbfwrljsmaflkelfv): auth.users is the account, store_publishers.handle
-- is the public name shown to an opponent. Nothing else is assumed.
--
-- Trust model: clients never write these tables directly. Every mutation is
-- a security-definer RPC below, and the score a client claims is only ever
-- accepted inside server-checked bounds (range, minimum time to reach 95%
-- for the difficulty, sample shape, one finish per match). The server cannot
-- re-render Compose, so it cannot recompute the match percentage itself;
-- the bounds are the anti-cheat, and they are deliberately tight enough that
-- an instant or impossible claim is refused rather than recorded.
--
-- Target ids are the 25 original CodeFlash target screens the client ships
-- (PreviewMatchTargets.kt); the two lists must stay in step, because the
-- server picks the target and the client renders it.

begin;

create extension if not exists pgcrypto;

-- ---------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------

create table if not exists public.preview_match_ratings (
  user_id    uuid primary key references auth.users(id) on delete cascade,
  rating     integer not null default 1200 check (rating between 100 and 4000),
  wins       integer not null default 0 check (wins >= 0),
  losses     integer not null default 0 check (losses >= 0),
  draws      integer not null default 0 check (draws >= 0),
  matches    integer not null default 0 check (matches >= 0),
  updated_at timestamptz not null default now()
);

create table if not exists public.preview_match_recordings (
  id          uuid primary key default gen_random_uuid(),
  user_id     uuid not null references auth.users(id) on delete cascade,
  target_id   text not null check (char_length(target_id) between 3 and 64),
  difficulty  integer not null check (difficulty between 1 and 3),
  duration_ms integer not null check (duration_ms between 5000 and 900000),
  final_pct   numeric(5,2) not null check (final_pct between 95 and 100),
  -- [{t: elapsed ms, pct: match %}, ...] as the run actually progressed.
  samples     jsonb not null check (jsonb_typeof(samples) = 'array'),
  created_at  timestamptz not null default now()
);
create index if not exists preview_match_recordings_pick_idx
  on public.preview_match_recordings (difficulty, created_at desc);

create table if not exists public.preview_matches (
  id               uuid primary key default gen_random_uuid(),
  mode             text not null check (mode in ('ranked', 'friend', 'ghost')),
  status           text not null default 'waiting'
                     check (status in ('waiting', 'active', 'finished', 'abandoned', 'cancelled')),
  difficulty       integer not null check (difficulty between 1 and 3),
  round            integer not null default 1 check (round between 1 and 99),
  target_id        text not null,
  host_id          uuid not null references auth.users(id) on delete cascade,
  guest_id         uuid references auth.users(id) on delete set null,
  recording_id     uuid references public.preview_match_recordings(id) on delete set null,
  host_pct         numeric(5,2) not null default 0 check (host_pct between 0 and 100),
  guest_pct        numeric(5,2) not null default 0 check (guest_pct between 0 and 100),
  winner_id        uuid references auth.users(id) on delete set null,
  finish_reason    text check (finish_reason in ('reached_95', 'time_up', 'left', 'abandoned', 'draw')),
  rating_delta_host  integer,
  rating_delta_guest integer,
  started_at       timestamptz,
  ends_at          timestamptz,
  finished_at      timestamptz,
  host_last_seen   timestamptz not null default now(),
  guest_last_seen  timestamptz,
  created_at       timestamptz not null default now(),
  updated_at       timestamptz not null default now(),
  check (guest_id is null or guest_id <> host_id),
  check (mode <> 'ghost' or recording_id is not null)
);
create index if not exists preview_matches_host_idx
  on public.preview_matches (host_id, created_at desc);
create index if not exists preview_matches_guest_idx
  on public.preview_matches (guest_id, created_at desc);

create table if not exists public.preview_match_queue (
  user_id     uuid primary key references auth.users(id) on delete cascade,
  difficulty  integer not null check (difficulty between 1 and 3),
  rating      integer not null,
  enqueued_at timestamptz not null default now()
);

create table if not exists public.preview_match_friend_codes (
  code       text primary key check (code ~ '^[A-Z0-9]{6}$'),
  match_id   uuid not null unique references public.preview_matches(id) on delete cascade,
  host_id    uuid not null references auth.users(id) on delete cascade,
  claimed_by uuid references auth.users(id) on delete set null,
  expires_at timestamptz not null,
  created_at timestamptz not null default now()
);

-- ---------------------------------------------------------------------------
-- Row-level security: participants read their own matches, nobody writes
-- directly (the RPCs below are the only write path).
-- ---------------------------------------------------------------------------

alter table public.preview_match_ratings    enable row level security;
alter table public.preview_match_recordings enable row level security;
alter table public.preview_matches          enable row level security;
alter table public.preview_match_queue      enable row level security;
alter table public.preview_match_friend_codes enable row level security;

drop policy if exists preview_match_ratings_own on public.preview_match_ratings;
create policy preview_match_ratings_own on public.preview_match_ratings
  for select to authenticated using (user_id = auth.uid());

-- A recording is a finished run's progress curve. Its owner can read it, and
-- any signed-in player may read finished runs: that is what a ghost race is,
-- and the curve carries no code and no identity beyond the row itself.
drop policy if exists preview_match_recordings_read on public.preview_match_recordings;
create policy preview_match_recordings_read on public.preview_match_recordings
  for select to authenticated using (user_id = auth.uid() or final_pct >= 95);

drop policy if exists preview_matches_participants on public.preview_matches;
create policy preview_matches_participants on public.preview_matches
  for select to authenticated using (host_id = auth.uid() or guest_id = auth.uid());

drop policy if exists preview_match_queue_own on public.preview_match_queue;
create policy preview_match_queue_own on public.preview_match_queue
  for select to authenticated using (user_id = auth.uid());

-- Only the host may read a friend code back; joining goes through the RPC,
-- so a code cannot be enumerated by reading the table.
drop policy if exists preview_match_friend_codes_host on public.preview_match_friend_codes;
create policy preview_match_friend_codes_host on public.preview_match_friend_codes
  for select to authenticated using (host_id = auth.uid());

revoke all on public.preview_match_ratings, public.preview_match_recordings,
  public.preview_matches, public.preview_match_queue, public.preview_match_friend_codes
  from anon, authenticated;
grant select on public.preview_match_ratings, public.preview_match_recordings,
  public.preview_matches, public.preview_match_queue, public.preview_match_friend_codes
  to authenticated;

-- Realtime: match rows stream to participants (postgres_changes honours the
-- select policy above), and broadcast/presence on a per-match topic is
-- authorised for participants only. Guarded so the migration still applies
-- where the realtime schema is absent (a plain local Postgres).
do $$
begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime')
     and not exists (
       select 1 from pg_publication_tables
       where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'preview_matches'
     ) then
    alter publication supabase_realtime add table public.preview_matches;
  end if;

  if to_regclass('realtime.messages') is not null
     and exists (
       select 1 from information_schema.columns
       where table_schema = 'realtime' and table_name = 'messages' and column_name = 'topic'
     ) then
    execute 'drop policy if exists preview_match_topic_read on realtime.messages';
    execute $p$
      create policy preview_match_topic_read on realtime.messages
        for select to authenticated
        using (
          topic like 'preview-match:%'
          and exists (
            select 1 from public.preview_matches m
            where m.id::text = substring(topic from 15)
              and (m.host_id = auth.uid() or m.guest_id = auth.uid())
          )
        )
    $p$;
    execute 'drop policy if exists preview_match_topic_write on realtime.messages';
    execute $p$
      create policy preview_match_topic_write on realtime.messages
        for insert to authenticated
        with check (
          topic like 'preview-match:%'
          and exists (
            select 1 from public.preview_matches m
            where m.id::text = substring(topic from 15)
              and (m.host_id = auth.uid() or m.guest_id = auth.uid())
          )
        )
    $p$;
  end if;
end $$;

-- ---------------------------------------------------------------------------
-- Helpers (not callable by clients)
-- ---------------------------------------------------------------------------

create or replace function public.preview_match_targets(p_difficulty integer)
returns text[] language sql immutable as $$
  select case p_difficulty
    when 1 then array['pm-profile-card','pm-weather-now','pm-music-mini','pm-price-tag',
                      'pm-login-form','pm-stat-tile','pm-notification','pm-recipe-card','pm-toggle-panel']
    when 2 then array['pm-podcast-episode','pm-flight-card','pm-chat-bubble','pm-fitness-ring',
                      'pm-product-row','pm-calendar-day','pm-wallet-balance','pm-photo-grid']
    else        array['pm-banking-home','pm-food-delivery','pm-travel-detail','pm-news-front',
                      'pm-workout-plan','pm-smart-home','pm-course-player','pm-checkout']
  end
$$;

create or replace function public.preview_match_pick_target(p_difficulty integer, p_exclude text default null)
returns text language sql volatile as $$
  select t from unnest(public.preview_match_targets(p_difficulty)) as t
  where p_exclude is null or t <> p_exclude
  order by random() limit 1
$$;

-- Round length and the fastest a 95% claim may honestly arrive, per difficulty.
create or replace function public.preview_match_round_seconds(p_difficulty integer)
returns integer language sql immutable as $$
  select case p_difficulty when 1 then 240 when 2 then 360 else 480 end
$$;

create or replace function public.preview_match_min_finish_ms(p_difficulty integer)
returns integer language sql immutable as $$
  select case p_difficulty when 1 then 20000 when 2 then 35000 else 50000 end
$$;

create or replace function public.preview_match_rank_name(p_rating integer)
returns text language sql immutable as $$
  select case
    when p_rating >= 2200 then 'legend'
    when p_rating >= 1900 then 'master'
    when p_rating >= 1650 then 'diamond'
    when p_rating >= 1450 then 'platinum'
    when p_rating >= 1300 then 'gold'
    when p_rating >= 1150 then 'silver'
    else 'bronze'
  end
$$;

create or replace function public.preview_match_ensure_rating(p_user uuid)
returns public.preview_match_ratings
language plpgsql security definer set search_path = public, pg_temp as $$
declare r public.preview_match_ratings;
begin
  insert into public.preview_match_ratings (user_id) values (p_user)
    on conflict (user_id) do nothing;
  select * into r from public.preview_match_ratings where user_id = p_user;
  return r;
end $$;

create or replace function public.preview_match_json(m public.preview_matches, p_viewer uuid)
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp as $$
declare
  is_host boolean := m.host_id = p_viewer;
  opp uuid := case when is_host then m.guest_id else m.host_id end;
  opp_handle text;
  ghost jsonb;
begin
  if opp is not null then
    select handle into opp_handle from public.store_publishers where id = opp;
  end if;
  if m.mode = 'ghost' and m.recording_id is not null then
    select jsonb_build_object(
             'samples', r.samples, 'durationMs', r.duration_ms, 'finalPct', r.final_pct)
      into ghost
      from public.preview_match_recordings r where r.id = m.recording_id;
  end if;
  return jsonb_build_object(
    'id', m.id,
    'mode', m.mode,
    'status', m.status,
    'difficulty', m.difficulty,
    'round', m.round,
    'targetId', m.target_id,
    'youAreHost', is_host,
    'opponentHandle', opp_handle,
    'yourPct', case when is_host then m.host_pct else m.guest_pct end,
    'opponentPct', case when is_host then m.guest_pct else m.host_pct end,
    'winner', case
                when m.status <> 'finished' then null
                when m.winner_id is null then 'draw'
                when m.winner_id = p_viewer then 'you'
                else 'opponent' end,
    'finishReason', m.finish_reason,
    'ratingDelta', case when is_host then m.rating_delta_host else m.rating_delta_guest end,
    'startedAt', m.started_at,
    'endsAt', m.ends_at,
    'serverNow', now(),
    'ghost', ghost
  );
end $$;

-- Finishes a match exactly once (the status guard is the lock) and, for a
-- ranked match between two accounts, moves both ratings by Elo (K=32).
create or replace function public.preview_match_apply_finish(
  p_match uuid, p_winner uuid, p_reason text)
returns public.preview_matches
language plpgsql security definer set search_path = public, pg_temp as $$
declare
  m public.preview_matches;
  rh public.preview_match_ratings;
  rg public.preview_match_ratings;
  expected_host double precision;
  score_host double precision;
  delta_host integer;
  delta_guest integer;
begin
  update public.preview_matches
     set status = 'finished', winner_id = p_winner, finish_reason = p_reason,
         finished_at = now(), updated_at = now()
   where id = p_match and status in ('waiting', 'active')
  returning * into m;
  if m.id is null then
    select * into m from public.preview_matches where id = p_match;
    return m;
  end if;

  if m.mode = 'ranked' and m.guest_id is not null then
    rh := public.preview_match_ensure_rating(m.host_id);
    rg := public.preview_match_ensure_rating(m.guest_id);
    expected_host := 1.0 / (1.0 + power(10.0, (rg.rating - rh.rating) / 400.0));
    score_host := case when p_winner = m.host_id then 1.0
                       when p_winner = m.guest_id then 0.0 else 0.5 end;
    delta_host := round(32 * (score_host - expected_host));
    delta_guest := -delta_host;
    update public.preview_matches
       set rating_delta_host = delta_host, rating_delta_guest = delta_guest
     where id = m.id returning * into m;
    update public.preview_match_ratings
       set rating = least(4000, greatest(100, rating + delta_host)),
           wins = wins + (case when p_winner = m.host_id then 1 else 0 end),
           losses = losses + (case when p_winner = m.guest_id then 1 else 0 end),
           draws = draws + (case when p_winner is null then 1 else 0 end),
           matches = matches + 1, updated_at = now()
     where user_id = m.host_id;
    update public.preview_match_ratings
       set rating = least(4000, greatest(100, rating + delta_guest)),
           wins = wins + (case when p_winner = m.guest_id then 1 else 0 end),
           losses = losses + (case when p_winner = m.host_id then 1 else 0 end),
           draws = draws + (case when p_winner is null then 1 else 0 end),
           matches = matches + 1, updated_at = now()
     where user_id = m.guest_id;
  end if;
  return m;
end $$;

-- When the recorded run reached 95%, as a moment in this race; null off ghost.
create or replace function public.preview_match_ghost_deadline(m public.preview_matches)
returns timestamptz language sql stable security definer set search_path = public, pg_temp as $$
  select case when m.mode = 'ghost' and m.started_at is not null
              then m.started_at + make_interval(secs => r.duration_ms / 1000.0) end
    from public.preview_match_recordings r where r.id = m.recording_id
$$;

-- An abandoned round ends itself: if one side has gone quiet while the other
-- is still here, the present player takes it; if both vanished, the round is
-- abandoned with no winner and no rating movement. Also settles a round
-- whose clock ran out, on the higher match percentage.
create or replace function public.preview_match_settle(p_match uuid)
returns public.preview_matches
language plpgsql security definer set search_path = public, pg_temp as $$
declare m public.preview_matches;
begin
  select * into m from public.preview_matches where id = p_match for update;
  if m.id is null or m.status <> 'active' then return m; end if;

  -- The recorded run reaching 95% ends a ghost race at that moment, even
  -- though the round clock still has time on it.
  if m.mode = 'ghost' and public.preview_match_ghost_deadline(m) is not null
     and now() > public.preview_match_ghost_deadline(m) and m.host_pct < 95 then
    return public.preview_match_apply_finish(
      m.id,
      (select user_id from public.preview_match_recordings where id = m.recording_id),
      'reached_95');
  end if;

  if m.ends_at is not null and now() > m.ends_at then
    return public.preview_match_apply_finish(
      m.id,
      case when m.host_pct > m.guest_pct then m.host_id
           when m.guest_pct > m.host_pct then m.guest_id else null end,
      case when m.host_pct = m.guest_pct then 'draw' else 'time_up' end);
  end if;

  if m.mode <> 'ghost' and m.started_at is not null
     and now() - m.started_at > interval '60 seconds' then
    if m.guest_last_seen is not null
       and now() - m.host_last_seen > interval '45 seconds'
       and now() - m.guest_last_seen <= interval '20 seconds' then
      return public.preview_match_apply_finish(m.id, m.guest_id, 'abandoned');
    end if;
    if m.guest_last_seen is not null
       and now() - m.guest_last_seen > interval '45 seconds'
       and now() - m.host_last_seen <= interval '20 seconds' then
      return public.preview_match_apply_finish(m.id, m.host_id, 'abandoned');
    end if;
    if now() - m.host_last_seen > interval '120 seconds'
       and (m.guest_last_seen is null or now() - m.guest_last_seen > interval '120 seconds') then
      update public.preview_matches
         set status = 'abandoned', finish_reason = 'abandoned',
             finished_at = now(), updated_at = now()
       where id = m.id and status = 'active' returning * into m;
      return m;
    end if;
  end if;
  return m;
end $$;

-- A claimed run's samples must look like a run: bounded count, time only
-- moves forward inside the round, percentages in range, and the last sample
-- agrees with the claimed finish.
create or replace function public.preview_match_samples_ok(
  p_samples jsonb, p_final_pct numeric, p_elapsed_ms integer)
returns boolean language plpgsql immutable as $$
declare
  n integer;
  prev_t integer := -1;
  item jsonb;
  t integer;
  pct numeric;
begin
  if p_samples is null or jsonb_typeof(p_samples) <> 'array' then return false; end if;
  n := jsonb_array_length(p_samples);
  if n < 2 or n > 900 then return false; end if;
  for item in select * from jsonb_array_elements(p_samples) loop
    t := (item ->> 't')::integer;
    pct := (item ->> 'pct')::numeric;
    if t is null or pct is null then return false; end if;
    if t < prev_t or t < 0 or t > p_elapsed_ms + 5000 then return false; end if;
    if pct < 0 or pct > 100 then return false; end if;
    prev_t := t;
  end loop;
  pct := ((p_samples -> (n - 1)) ->> 'pct')::numeric;
  return abs(pct - p_final_pct) <= 5;
exception when others then
  return false;
end $$;

-- ---------------------------------------------------------------------------
-- Client RPCs (authenticated only; sign-in is required to play)
-- ---------------------------------------------------------------------------

create or replace function public.preview_match_me()
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare r public.preview_match_ratings;
begin
  if auth.uid() is null then
    return jsonb_build_object('ok', false, 'reason', 'auth');
  end if;
  r := public.preview_match_ensure_rating(auth.uid());
  return jsonb_build_object(
    'ok', true, 'rating', r.rating, 'rank', public.preview_match_rank_name(r.rating),
    'wins', r.wins, 'losses', r.losses, 'draws', r.draws, 'matches', r.matches);
end $$;

create or replace function public.preview_match_enqueue(p_difficulty integer)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  me uuid := auth.uid();
  r public.preview_match_ratings;
  opp public.preview_match_queue;
  m public.preview_matches;
  diff integer := least(3, greatest(1, coalesce(p_difficulty, 1)));
begin
  if me is null then return jsonb_build_object('ok', false, 'reason', 'auth'); end if;
  r := public.preview_match_ensure_rating(me);

  -- Already in a live match: hand it back rather than queueing twice.
  select * into m from public.preview_matches
   where (host_id = me or guest_id = me) and status in ('waiting', 'active')
     and mode = 'ranked'
   order by created_at desc limit 1;
  if m.id is not null then
    return jsonb_build_object('ok', true, 'state', 'matched',
                              'match', public.preview_match_json(public.preview_match_settle(m.id), me));
  end if;

  -- The rating window widens the longer the other player has waited, so a
  -- quiet queue still pairs people instead of stranding them.
  select * into opp from public.preview_match_queue q
   where q.user_id <> me and q.difficulty = diff
     and abs(q.rating - r.rating) <= least(800, 200 + extract(epoch from now() - q.enqueued_at)::integer * 10)
   order by q.enqueued_at
   for update skip locked
   limit 1;

  if opp.user_id is not null then
    delete from public.preview_match_queue where user_id in (me, opp.user_id);
    insert into public.preview_matches
      (mode, status, difficulty, target_id, host_id, guest_id, started_at, ends_at,
       host_last_seen, guest_last_seen)
    values ('ranked', 'active', diff, public.preview_match_pick_target(diff),
            opp.user_id, me, now(),
            now() + make_interval(secs => public.preview_match_round_seconds(diff)),
            now(), now())
    returning * into m;
    return jsonb_build_object('ok', true, 'state', 'matched',
                              'match', public.preview_match_json(m, me));
  end if;

  insert into public.preview_match_queue (user_id, difficulty, rating)
  values (me, diff, r.rating)
  on conflict (user_id) do update
    set difficulty = excluded.difficulty, rating = excluded.rating, enqueued_at = now();
  return jsonb_build_object('ok', true, 'state', 'searching', 'waitedSeconds', 0,
    'ghostAvailable', exists (
      select 1 from public.preview_match_recordings
       where difficulty = diff and user_id <> me and final_pct >= 95));
end $$;

-- Polled while searching: returns the match once paired, or, after a short
-- wait with no opponent, starts a race against a recorded real-player run.
create or replace function public.preview_match_poll()
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  me uuid := auth.uid();
  q public.preview_match_queue;
  m public.preview_matches;
  rec public.preview_match_recordings;
  waited integer;
begin
  if me is null then return jsonb_build_object('ok', false, 'reason', 'auth'); end if;

  select * into m from public.preview_matches
   where (host_id = me or guest_id = me) and status in ('waiting', 'active')
     and mode in ('ranked', 'ghost')
   order by created_at desc limit 1;
  if m.id is not null then
    delete from public.preview_match_queue where user_id = me;
    return jsonb_build_object('ok', true, 'state', 'matched',
                              'match', public.preview_match_json(public.preview_match_settle(m.id), me));
  end if;

  select * into q from public.preview_match_queue where user_id = me;
  if q.user_id is null then
    return jsonb_build_object('ok', true, 'state', 'idle');
  end if;
  waited := extract(epoch from now() - q.enqueued_at)::integer;

  if waited >= 15 then
    select * into rec from public.preview_match_recordings
     where difficulty = q.difficulty and user_id <> me and final_pct >= 95
       and created_at > now() - interval '90 days'
     order by random() limit 1;
    if rec.id is not null then
      delete from public.preview_match_queue where user_id = me;
      insert into public.preview_matches
        (mode, status, difficulty, target_id, host_id, recording_id, started_at, ends_at, host_last_seen)
      values ('ghost', 'active', q.difficulty, rec.target_id, me, rec.id, now(),
              now() + make_interval(secs => public.preview_match_round_seconds(q.difficulty)), now())
      returning * into m;
      return jsonb_build_object('ok', true, 'state', 'matched',
                                'match', public.preview_match_json(m, me));
    end if;
  end if;

  return jsonb_build_object('ok', true, 'state', 'searching', 'waitedSeconds', waited,
    'ghostAvailable', exists (
      select 1 from public.preview_match_recordings
       where difficulty = q.difficulty and user_id <> me and final_pct >= 95));
end $$;

create or replace function public.preview_match_start_ghost(p_difficulty integer)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  me uuid := auth.uid();
  rec public.preview_match_recordings;
  m public.preview_matches;
  diff integer := least(3, greatest(1, coalesce(p_difficulty, 1)));
begin
  if me is null then return jsonb_build_object('ok', false, 'reason', 'auth'); end if;
  select * into rec from public.preview_match_recordings
   where difficulty = diff and user_id <> me and final_pct >= 95
     and created_at > now() - interval '90 days'
   order by random() limit 1;
  if rec.id is null then
    return jsonb_build_object('ok', false, 'reason', 'no_recording');
  end if;
  delete from public.preview_match_queue where user_id = me;
  insert into public.preview_matches
    (mode, status, difficulty, target_id, host_id, recording_id, started_at, ends_at, host_last_seen)
  values ('ghost', 'active', diff, rec.target_id, me, rec.id, now(),
          now() + make_interval(secs => public.preview_match_round_seconds(diff)), now())
  returning * into m;
  return jsonb_build_object('ok', true, 'state', 'matched',
                            'match', public.preview_match_json(m, me));
end $$;

create or replace function public.preview_match_cancel_queue()
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if auth.uid() is null then return jsonb_build_object('ok', false, 'reason', 'auth'); end if;
  delete from public.preview_match_queue where user_id = auth.uid();
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.preview_match_create_friend()
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  me uuid := auth.uid();
  m public.preview_matches;
  code text;
  alphabet constant text := 'ABCDEFGHJKMNPQRSTUVWXYZ23456789';
  i integer;
begin
  if me is null then return jsonb_build_object('ok', false, 'reason', 'auth'); end if;
  -- One open invitation at a time: a fresh code replaces a stale waiting room.
  update public.preview_matches set status = 'cancelled', updated_at = now()
   where host_id = me and mode = 'friend' and status = 'waiting';

  insert into public.preview_matches (mode, status, difficulty, round, target_id, host_id, host_last_seen)
  values ('friend', 'waiting', 1, 1, public.preview_match_pick_target(1), me, now())
  returning * into m;

  loop
    code := '';
    for i in 1..6 loop
      code := code || substr(alphabet, 1 + floor(random() * length(alphabet))::integer, 1);
    end loop;
    begin
      insert into public.preview_match_friend_codes (code, match_id, host_id, expires_at)
      values (code, m.id, me, now() + interval '30 minutes');
      exit;
    exception when unique_violation then
      -- Collision with a live code: draw another.
    end;
  end loop;

  return jsonb_build_object('ok', true, 'code', code,
                            'match', public.preview_match_json(m, me));
end $$;

create or replace function public.preview_match_join_friend(p_code text)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  me uuid := auth.uid();
  fc public.preview_match_friend_codes;
  m public.preview_matches;
begin
  if me is null then return jsonb_build_object('ok', false, 'reason', 'auth'); end if;
  select * into fc from public.preview_match_friend_codes
   where code = upper(trim(coalesce(p_code, ''))) for update;
  if fc.code is null or fc.expires_at < now() then
    return jsonb_build_object('ok', false, 'reason', 'bad_code');
  end if;
  if fc.host_id = me then
    return jsonb_build_object('ok', false, 'reason', 'own_code');
  end if;
  select * into m from public.preview_matches where id = fc.match_id for update;
  if m.id is null or m.status <> 'waiting' or m.guest_id is not null then
    return jsonb_build_object('ok', false, 'reason', 'already_started');
  end if;
  update public.preview_match_friend_codes set claimed_by = me where code = fc.code;
  update public.preview_matches
     set guest_id = me, status = 'active', started_at = now(),
         ends_at = now() + make_interval(secs => public.preview_match_round_seconds(m.difficulty)),
         host_last_seen = now(), guest_last_seen = now(), updated_at = now()
   where id = m.id returning * into m;
  return jsonb_build_object('ok', true, 'match', public.preview_match_json(m, me));
end $$;

create or replace function public.preview_match_state(p_match uuid)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  me uuid := auth.uid();
  m public.preview_matches;
begin
  if me is null then return jsonb_build_object('ok', false, 'reason', 'auth'); end if;
  select * into m from public.preview_matches where id = p_match;
  if m.id is null or (m.host_id <> me and m.guest_id <> me) then
    return jsonb_build_object('ok', false, 'reason', 'not_found');
  end if;
  -- Reading state is also the heartbeat that keeps a present player present.
  update public.preview_matches
     set host_last_seen = case when host_id = me then now() else host_last_seen end,
         guest_last_seen = case when guest_id = me then now() else guest_last_seen end
   where id = m.id;
  m := public.preview_match_settle(m.id);
  return jsonb_build_object('ok', true, 'match', public.preview_match_json(m, me));
end $$;

create or replace function public.preview_match_progress(p_match uuid, p_pct numeric)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  me uuid := auth.uid();
  m public.preview_matches;
  elapsed_ms integer;
begin
  if me is null then return jsonb_build_object('ok', false, 'reason', 'auth'); end if;
  if p_pct is null or p_pct < 0 or p_pct > 100 then
    return jsonb_build_object('ok', false, 'reason', 'bad_pct');
  end if;
  select * into m from public.preview_matches where id = p_match for update;
  if m.id is null or (m.host_id <> me and m.guest_id <> me) then
    return jsonb_build_object('ok', false, 'reason', 'not_found');
  end if;
  if m.status <> 'active' then
    return jsonb_build_object('ok', true, 'match', public.preview_match_json(m, me));
  end if;

  elapsed_ms := extract(epoch from now() - m.started_at)::integer * 1000;
  -- A 95% claim faster than the difficulty's floor is not a run; it is refused
  -- and the stored progress is capped below the line instead of finishing.
  if p_pct >= 95 and elapsed_ms < public.preview_match_min_finish_ms(m.difficulty) then
    p_pct := 94;
  end if;

  update public.preview_matches
     set host_pct = case when host_id = me then p_pct else host_pct end,
         guest_pct = case when guest_id = me then p_pct else guest_pct end,
         host_last_seen = case when host_id = me then now() else host_last_seen end,
         guest_last_seen = case when guest_id = me then now() else guest_last_seen end,
         updated_at = now()
   where id = m.id returning * into m;

  if p_pct >= 95 and m.mode = 'ghost'
     and public.preview_match_ghost_deadline(m) is not null
     and now() > public.preview_match_ghost_deadline(m) then
    m := public.preview_match_apply_finish(
      m.id,
      (select user_id from public.preview_match_recordings where id = m.recording_id),
      'reached_95');
  elsif p_pct >= 95 then
    m := public.preview_match_apply_finish(m.id, me, 'reached_95');
  else
    m := public.preview_match_settle(m.id);
  end if;
  return jsonb_build_object('ok', true, 'match', public.preview_match_json(m, me));
end $$;

-- The explicit finish claim, carrying the run's samples so a real run can be
-- kept as a ghost for the next player who finds an empty queue.
create or replace function public.preview_match_finish(
  p_match uuid, p_pct numeric, p_samples jsonb default null)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  me uuid := auth.uid();
  m public.preview_matches;
  elapsed_ms integer;
begin
  if me is null then return jsonb_build_object('ok', false, 'reason', 'auth'); end if;
  if p_pct is null or p_pct < 0 or p_pct > 100 then
    return jsonb_build_object('ok', false, 'reason', 'bad_pct');
  end if;
  select * into m from public.preview_matches where id = p_match for update;
  if m.id is null or (m.host_id <> me and m.guest_id <> me) then
    return jsonb_build_object('ok', false, 'reason', 'not_found');
  end if;
  if m.status = 'finished' then
    return jsonb_build_object('ok', true, 'match', public.preview_match_json(m, me));
  end if;
  if m.status <> 'active' then
    return jsonb_build_object('ok', false, 'reason', 'not_active');
  end if;

  elapsed_ms := extract(epoch from now() - m.started_at)::integer * 1000;
  if p_pct >= 95 then
    if elapsed_ms < public.preview_match_min_finish_ms(m.difficulty) then
      return jsonb_build_object('ok', false, 'reason', 'too_fast');
    end if;
    if p_samples is not null
       and not public.preview_match_samples_ok(p_samples, p_pct, elapsed_ms) then
      return jsonb_build_object('ok', false, 'reason', 'bad_samples');
    end if;
    update public.preview_matches
       set host_pct = case when host_id = me then p_pct else host_pct end,
           guest_pct = case when guest_id = me then p_pct else guest_pct end,
           updated_at = now()
     where id = m.id returning * into m;
    if m.mode = 'ghost' and public.preview_match_ghost_deadline(m) is not null
       and now() > public.preview_match_ghost_deadline(m) then
      m := public.preview_match_apply_finish(
        m.id,
        (select user_id from public.preview_match_recordings where id = m.recording_id),
        'reached_95');
      return jsonb_build_object('ok', true, 'match', public.preview_match_json(m, me));
    end if;
    m := public.preview_match_apply_finish(m.id, me, 'reached_95');
    -- Keep the run for ghost races. Only a win against a person (ranked or
    -- friend) joins the pool, so ghosts never breed ghosts.
    if m.winner_id = me and m.mode in ('ranked', 'friend') and p_samples is not null then
      insert into public.preview_match_recordings
        (user_id, target_id, difficulty, duration_ms, final_pct, samples)
      values (me, m.target_id, m.difficulty,
              least(900000, greatest(5000, elapsed_ms)), p_pct, p_samples);
    end if;
  else
    -- Below the line only the clock can end the round.
    m := public.preview_match_settle(m.id);
    if m.status = 'active' then
      return jsonb_build_object('ok', false, 'reason', 'not_finished',
                                'match', public.preview_match_json(m, me));
    end if;
  end if;
  return jsonb_build_object('ok', true, 'match', public.preview_match_json(m, me));
end $$;

-- Friend rematch: the next round steps the difficulty up gradually
-- (rounds 1-2 easy, 3-4 medium, 5+ hard) and never repeats the last target.
-- p_round is the round being left, so both players tapping rematch cannot
-- skip a round.
create or replace function public.preview_match_rematch(p_match uuid, p_round integer)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  me uuid := auth.uid();
  m public.preview_matches;
  next_round integer;
  next_diff integer;
begin
  if me is null then return jsonb_build_object('ok', false, 'reason', 'auth'); end if;
  select * into m from public.preview_matches where id = p_match for update;
  if m.id is null or (m.host_id <> me and m.guest_id <> me) then
    return jsonb_build_object('ok', false, 'reason', 'not_found');
  end if;
  if m.mode <> 'friend' then
    return jsonb_build_object('ok', false, 'reason', 'not_friend');
  end if;
  if m.status = 'active' and m.round = p_round + 1 then
    return jsonb_build_object('ok', true, 'match', public.preview_match_json(m, me));
  end if;
  if m.status <> 'finished' or m.round <> p_round or m.guest_id is null then
    return jsonb_build_object('ok', false, 'reason', 'not_finished');
  end if;
  next_round := m.round + 1;
  next_diff := least(3, 1 + (next_round - 1) / 2);
  update public.preview_matches
     set round = next_round, difficulty = next_diff,
         target_id = public.preview_match_pick_target(next_diff, m.target_id),
         status = 'active', host_pct = 0, guest_pct = 0, winner_id = null,
         finish_reason = null, rating_delta_host = null, rating_delta_guest = null,
         started_at = now(),
         ends_at = now() + make_interval(secs => public.preview_match_round_seconds(next_diff)),
         finished_at = null, host_last_seen = now(), guest_last_seen = now(),
         updated_at = now()
   where id = m.id returning * into m;
  return jsonb_build_object('ok', true, 'match', public.preview_match_json(m, me));
end $$;

create or replace function public.preview_match_leave(p_match uuid)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  me uuid := auth.uid();
  m public.preview_matches;
begin
  if me is null then return jsonb_build_object('ok', false, 'reason', 'auth'); end if;
  delete from public.preview_match_queue where user_id = me;
  select * into m from public.preview_matches where id = p_match for update;
  if m.id is null or (m.host_id <> me and m.guest_id <> me) then
    return jsonb_build_object('ok', true);
  end if;
  if m.status = 'waiting' then
    update public.preview_matches set status = 'cancelled', updated_at = now()
     where id = m.id returning * into m;
  elsif m.status = 'active' then
    m := public.preview_match_apply_finish(
      m.id,
      case when m.mode = 'ghost'
             then (select user_id from public.preview_match_recordings where id = m.recording_id)
           when m.host_id = me then m.guest_id else m.host_id end,
      'left');
  end if;
  return jsonb_build_object('ok', true, 'match', public.preview_match_json(m, me));
end $$;

-- Helpers stay private; only the client RPCs are executable, and only signed in.
revoke all on function
  public.preview_match_targets(integer),
  public.preview_match_pick_target(integer, text),
  public.preview_match_round_seconds(integer),
  public.preview_match_min_finish_ms(integer),
  public.preview_match_rank_name(integer),
  public.preview_match_ensure_rating(uuid),
  public.preview_match_json(public.preview_matches, uuid),
  public.preview_match_apply_finish(uuid, uuid, text),
  public.preview_match_settle(uuid),
  public.preview_match_samples_ok(jsonb, numeric, integer),
  public.preview_match_ghost_deadline(public.preview_matches)
  from public, anon, authenticated;

revoke all on function
  public.preview_match_me(),
  public.preview_match_enqueue(integer),
  public.preview_match_poll(),
  public.preview_match_start_ghost(integer),
  public.preview_match_cancel_queue(),
  public.preview_match_create_friend(),
  public.preview_match_join_friend(text),
  public.preview_match_state(uuid),
  public.preview_match_progress(uuid, numeric),
  public.preview_match_finish(uuid, numeric, jsonb),
  public.preview_match_rematch(uuid, integer),
  public.preview_match_leave(uuid)
  from public, anon;
grant execute on function
  public.preview_match_me(),
  public.preview_match_enqueue(integer),
  public.preview_match_poll(),
  public.preview_match_start_ghost(integer),
  public.preview_match_cancel_queue(),
  public.preview_match_create_friend(),
  public.preview_match_join_friend(text),
  public.preview_match_state(uuid),
  public.preview_match_progress(uuid, numeric),
  public.preview_match_finish(uuid, numeric, jsonb),
  public.preview_match_rematch(uuid, integer),
  public.preview_match_leave(uuid)
  to authenticated;

commit;
