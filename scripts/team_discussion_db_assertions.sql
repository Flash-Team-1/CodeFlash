-- Assertions for 026_team_discussion.sql, run by local-db.yml against a
-- disposable local Supabase, AFTER team_collaboration_db_assertions.sql in
-- the same database. Uses its own fixture users/team (6666.../d*) so the
-- two files cannot interfere. Exercises posting (code fence + mentions),
-- replies, reactions, pinning, member labels, edit/delete, unread/typing,
-- outsider/kicked/stable denial and RLS. Any failed expectation raises.

begin;

-- Fixture users: owner, editor, viewer, outsider, admin, soon-kicked.
insert into auth.users (id, email) values
  ('66666666-6666-6666-6666-666666666661', 'downer@test.local'),
  ('66666666-6666-6666-6666-666666666662', 'deditor@test.local'),
  ('66666666-6666-6666-6666-666666666663', 'dviewer@test.local'),
  ('66666666-6666-6666-6666-666666666664', 'doutsider@test.local'),
  ('66666666-6666-6666-6666-666666666665', 'dadmin@test.local'),
  ('66666666-6666-6666-6666-666666666666', 'dkicked@test.local')
on conflict (id) do nothing;
insert into public.store_publishers (id, handle, verified) values
  ('66666666-6666-6666-6666-666666666661', 'downer', true),
  ('66666666-6666-6666-6666-666666666662', 'deditor', false),
  ('66666666-6666-6666-6666-666666666663', 'dviewer', false),
  ('66666666-6666-6666-6666-666666666664', 'doutsider', false),
  ('66666666-6666-6666-6666-666666666665', 'dadmin', false),
  ('66666666-6666-6666-6666-666666666666', 'dkicked', false)
on conflict (id) do nothing;
-- dadmin is a store admin so this file can pin the flag to its default
-- (beta audience) regardless of what ran before it.
insert into public.store_admins (user_id) values
  ('66666666-6666-6666-6666-666666666665') on conflict do nothing;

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
  owner uuid := '66666666-6666-6666-6666-666666666661';
  editor uuid := '66666666-6666-6666-6666-666666666662';
  viewer uuid := '66666666-6666-6666-6666-666666666663';
  outsider uuid := '66666666-6666-6666-6666-666666666664';
  admin uuid := '66666666-6666-6666-6666-666666666665';
  kicked uuid := '66666666-6666-6666-6666-666666666666';
  team uuid; proj uuid; other_team uuid; invite uuid;
  msg1 uuid; msg2 uuid; msg3 uuid; msgp uuid; other_msg uuid;
  r jsonb; denied boolean; n integer;
begin
  perform pg_temp.act_as(admin);
  perform public.team_admin_set_flag(true, 'beta', '{}', 100);

  -- Owner creates the team (beta) + one project; invite the cast.
  perform pg_temp.act_as(owner);
  team := (public.team_create('Discussion', null, 'beta')->>'id')::uuid;
  proj := (public.team_share_project(team, 'Demo', 'demo',
    '[{"path":"Main.kt","content":"hello"}]'::jsonb, 'beta')->>'projectId')::uuid;
  invite := (public.team_invite_username(team, 'deditor', 'editor', 'beta')->>'inviteId')::uuid;
  perform pg_temp.act_as(editor);
  perform public.team_respond_invite(invite, true, 'beta');
  perform pg_temp.act_as(owner);
  invite := (public.team_invite_username(team, 'dviewer', 'viewer', 'beta')->>'inviteId')::uuid;
  perform pg_temp.act_as(viewer);
  perform public.team_respond_invite(invite, true, 'beta');
  perform pg_temp.act_as(owner);
  invite := (public.team_invite_username(team, 'dadmin', 'admin', 'beta')->>'inviteId')::uuid;
  perform pg_temp.act_as(admin);
  perform public.team_respond_invite(invite, true, 'beta');
  perform pg_temp.act_as(owner);
  invite := (public.team_invite_username(team, 'dkicked', 'viewer', 'beta')->>'inviteId')::uuid;
  perform pg_temp.act_as(kicked);
  perform public.team_respond_invite(invite, true, 'beta');

  -- Editor posts with a code fence: @downer outside it notifies the owner,
  -- @dviewer inside it and the @deditor self-mention notify nobody.
  perform pg_temp.act_as(editor);
  msg1 := (public.team_discussion_post(team, null,
    E'hello @downer @deditor\n```kotlin\nval x = "@dviewer"\n```\nship it',
    null, 'beta')->>'id')::uuid;
  perform pg_temp.act_as(owner);
  if not exists (select 1 from public.team_notifications
                 where user_id = owner and kind = 'mention'
                   and payload->>'discussionMessageId' = msg1::text
                   and payload->>'teamId' = team::text) then
    raise exception 'ASSERT: mention notification missing for owner';
  end if;
  perform pg_temp.act_as(viewer);
  if exists (select 1 from public.team_notifications
             where user_id = viewer and kind = 'mention'
               and payload->>'discussionMessageId' = msg1::text) then
    raise exception 'ASSERT: mention inside code fence must not notify';
  end if;
  perform pg_temp.act_as(editor);
  if exists (select 1 from public.team_notifications
             where user_id = editor and kind = 'mention'
               and payload->>'discussionMessageId' = msg1::text) then
    raise exception 'ASSERT: self-mention must not notify';
  end if;

  -- Viewer replies; the replied-to author gets a 'comment' notification.
  perform pg_temp.act_as(viewer);
  msg2 := (public.team_discussion_post(team, null, 'looks good', msg1, 'beta')->>'id')::uuid;
  perform pg_temp.act_as(editor);
  if not exists (select 1 from public.team_notifications
                 where user_id = editor and kind = 'comment'
                   and payload->>'discussionMessageId' = msg2::text) then
    raise exception 'ASSERT: reply notification missing for editor';
  end if;

  -- List as viewer: both messages, reply quote resolved, unread = msg1
  -- only (msg2 is the viewer's own), no read marker yet.
  perform pg_temp.act_as(viewer);
  r := public.team_discussion_list(team, null, 100, 'beta');
  if jsonb_array_length(r->'messages') <> 2
     or (r->>'unread')::int <> 1 or r->'lastReadAt' <> 'null'::jsonb then
    raise exception 'ASSERT: initial list/unread mismatch: %', r;
  end if;
  if not exists (select 1 from jsonb_array_elements(r->'messages') e
                 where e->>'id' = msg2::text and e->>'replyTo' = msg1::text
                   and e->>'replyAuthorLabel' = 'deditor'
                   and e->>'replyBody' like 'hello @downer%'
                   and (e->>'mine')::boolean) then
    raise exception 'ASSERT: reply quote fields mismatch: %', r;
  end if;
  if not exists (select 1 from jsonb_array_elements(r->'messages') e
                 where e->>'id' = msg1::text and e->>'handle' = 'deditor'
                   and e->>'role' = 'editor'
                   and e->>'body' like '%```kotlin%'
                   and not (e->>'mine')::boolean
                   and not (e->>'edited')::boolean
                   and not (e->>'pinned')::boolean) then
    raise exception 'ASSERT: first message fields mismatch: %', r;
  end if;

  -- Mark read clears unread; a new owner post (mentioning a non-member,
  -- who must not be notified) makes it 1 again. Limit returns the latest.
  perform public.team_discussion_mark_read(team, 'beta');
  r := public.team_discussion_list(team, null, 100, 'beta');
  if (r->>'unread')::int <> 0 or r->'lastReadAt' = 'null'::jsonb then
    raise exception 'ASSERT: mark_read must clear unread: %', r;
  end if;
  perform pg_temp.act_as(owner);
  msg3 := (public.team_discussion_post(team, null, 'ping @doutsider', null, 'beta')->>'id')::uuid;
  perform pg_temp.act_as(viewer);
  r := public.team_discussion_list(team, null, 2, 'beta');
  if jsonb_array_length(r->'messages') <> 2
     or r->'messages'->0->>'id' <> msg2::text
     or r->'messages'->1->>'id' <> msg3::text
     or (r->>'unread')::int <> 1 then
    raise exception 'ASSERT: latest-limit list/unread mismatch: %', r;
  end if;

  -- Project scope is separate from the team-wide channel.
  perform pg_temp.act_as(editor);
  msgp := (public.team_discussion_post(team, proj, 'project only', null, 'beta')->>'id')::uuid;
  r := public.team_discussion_list(team, null, 100, 'beta');
  if exists (select 1 from jsonb_array_elements(r->'messages') e
             where e->>'id' = msgp::text) then
    raise exception 'ASSERT: project message leaked into team channel';
  end if;
  r := public.team_discussion_list(team, proj, 100, 'beta');
  if jsonb_array_length(r->'messages') <> 1
     or r->'messages'->0->>'id' <> msgp::text
     or r->'messages'->0->>'projectId' <> proj::text then
    raise exception 'ASSERT: project channel mismatch: %', r;
  end if;

  -- Reactions toggle; a non-allowlisted emoji is rejected.
  perform pg_temp.act_as(viewer);
  r := public.team_discussion_react(msg1, '❤️', 'beta');
  if not (r->>'active')::boolean or (r->>'count')::int <> 1 then
    raise exception 'ASSERT: reaction should activate at count 1: %', r;
  end if;
  perform pg_temp.act_as(owner);
  r := public.team_discussion_list(team, null, 100, 'beta');
  if not exists (select 1 from jsonb_array_elements(r->'messages') e,
                        jsonb_array_elements(e->'reactions') x
                 where e->>'id' = msg1::text and x->>'emoji' = '❤️'
                   and (x->>'count')::int = 1
                   and not (x->>'mine')::boolean) then
    raise exception 'ASSERT: reaction missing from list: %', r;
  end if;
  perform pg_temp.act_as(viewer);
  r := public.team_discussion_react(msg1, '❤️', 'beta');
  if (r->>'active')::boolean or (r->>'count')::int <> 0 then
    raise exception 'ASSERT: second reaction should toggle off: %', r;
  end if;
  denied := false;
  begin perform public.team_discussion_react(msg1, '💩', 'beta');
  exception when others then denied := true; end;
  if not denied then raise exception 'ASSERT: bad emoji must be rejected'; end if;

  -- Pinning is Owner/Admin only.
  perform pg_temp.act_as(editor);
  denied := false;
  begin perform public.team_discussion_pin(msg1, true, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: editor pin must be rejected'; end if;
  perform pg_temp.act_as(owner);
  perform public.team_discussion_pin(msg1, true, 'beta');
  perform pg_temp.act_as(admin);
  perform public.team_discussion_pin(msg3, true, 'beta');
  perform pg_temp.act_as(viewer);
  r := public.team_discussion_list(team, null, 100, 'beta');
  if not exists (select 1 from jsonb_array_elements(r->'messages') e
                 where e->>'id' = msg1::text and (e->>'pinned')::boolean
                   and e->>'pinnedByLabel' = 'downer') then
    raise exception 'ASSERT: pinned fields mismatch: %', r;
  end if;

  -- Member labels: owner sets, editor cannot, blank clears, >40 rejected.
  perform pg_temp.act_as(owner);
  perform public.team_set_member_label(team, editor, 'Lead Dev', 'beta');
  perform pg_temp.act_as(editor);
  denied := false;
  begin perform public.team_set_member_label(team, viewer, 'Nope', 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: editor label change must be rejected'; end if;
  r := public.team_discussion_list(team, null, 100, 'beta');
  if not exists (select 1 from jsonb_array_elements(r->'messages') e
                 where e->>'id' = msg1::text and e->>'label' = 'Lead Dev') then
    raise exception 'ASSERT: member label missing from message: %', r;
  end if;
  r := public.team_members_list(team, 'beta');
  if not exists (select 1 from jsonb_array_elements(r) e
                 where e->>'userId' = editor::text
                   and e->>'label' = 'Lead Dev') then
    raise exception 'ASSERT: member label missing from members list: %', r;
  end if;
  perform pg_temp.act_as(owner);
  perform public.team_set_member_label(team, viewer, '   ', 'beta');
  r := public.team_members_list(team, 'beta');
  if not exists (select 1 from jsonb_array_elements(r) e
                 where e->>'userId' = viewer::text
                   and e->'label' = 'null'::jsonb) then
    raise exception 'ASSERT: blank label must clear to null: %', r;
  end if;
  denied := false;
  begin perform public.team_set_member_label(team, viewer, repeat('x', 41), 'beta');
  exception when others then denied := true; end;
  if not denied then raise exception 'ASSERT: label over 40 chars must be rejected'; end if;

  -- Edit is author-only.
  perform pg_temp.act_as(editor);
  perform public.team_discussion_edit(msg1, 'edited hello', 'beta');
  perform pg_temp.act_as(viewer);
  denied := false;
  begin perform public.team_discussion_edit(msg1, 'hijack', 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: editing another member''s message must be rejected'; end if;
  r := public.team_discussion_list(team, null, 100, 'beta');
  if not exists (select 1 from jsonb_array_elements(r->'messages') e
                 where e->>'id' = msg1::text and e->>'body' = 'edited hello'
                   and (e->>'edited')::boolean) then
    raise exception 'ASSERT: edited message mismatch: %', r;
  end if;

  -- Typing: the heartbeat returns the OTHER fresh typists, never oneself.
  perform pg_temp.act_as(editor);
  r := public.team_discussion_typing(team, true, 'beta');
  if exists (select 1 from jsonb_array_elements(r) e
             where e->>'userId' = editor::text) then
    raise exception 'ASSERT: typing must not include oneself: %', r;
  end if;
  perform pg_temp.act_as(owner);
  r := public.team_discussion_typing(team, true, 'beta');
  if not exists (select 1 from jsonb_array_elements(r) e
                 where e->>'userId' = editor::text
                   and e->>'label' = 'deditor') then
    raise exception 'ASSERT: typing editor missing: %', r;
  end if;

  -- Outsider: no list, no post, and the earlier @doutsider mention (not a
  -- member) produced no notification. A reply across teams is rejected.
  perform pg_temp.act_as(outsider);
  denied := false;
  begin perform public.team_discussion_list(team, null, 100, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: outsider list must be rejected'; end if;
  denied := false;
  begin perform public.team_discussion_post(team, null, 'let me in', null, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: outsider post must be rejected'; end if;
  if exists (select 1 from public.team_notifications
             where user_id = outsider and kind = 'mention'
               and payload->>'discussionMessageId' = msg3::text) then
    raise exception 'ASSERT: mentioning a non-member must not notify';
  end if;
  other_team := (public.team_create('Other', null, 'beta')->>'id')::uuid;
  other_msg := (public.team_discussion_post(other_team, null, 'elsewhere', null, 'beta')->>'id')::uuid;
  perform pg_temp.act_as(editor);
  denied := false;
  begin perform public.team_discussion_post(team, null, 'cross reply', other_msg, 'beta');
  exception when others then denied := true; end;
  if not denied then raise exception 'ASSERT: reply to another team''s message must be rejected'; end if;

  -- Stable edition is denied while the flag audience is beta.
  denied := false;
  begin perform public.team_discussion_post(team, null, 'stable post', null, 'stable');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: stable post must be rejected while audience=beta'; end if;
  denied := false;
  begin perform public.team_discussion_list(team, null, 100, 'stable');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: stable list must be rejected while audience=beta'; end if;

  -- Delete: viewer cannot delete the owner's message; owner deletes the
  -- viewer's (soft: body blanked) and the pinned msg3 (pin cleared);
  -- the editor deletes their own project message.
  perform pg_temp.act_as(viewer);
  denied := false;
  begin perform public.team_discussion_delete(msg3, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: viewer deleting owner message must be rejected'; end if;
  perform pg_temp.act_as(owner);
  perform public.team_discussion_delete(msg2, 'beta');
  perform public.team_discussion_delete(msg3, 'beta');
  perform pg_temp.act_as(editor);
  perform public.team_discussion_delete(msgp, 'beta');
  r := public.team_discussion_list(team, null, 100, 'beta');
  if not exists (select 1 from jsonb_array_elements(r->'messages') e
                 where e->>'id' = msg2::text and (e->>'deleted')::boolean
                   and e->>'body' = '') then
    raise exception 'ASSERT: deleted message must stay with blank body: %', r;
  end if;
  if not exists (select 1 from jsonb_array_elements(r->'messages') e
                 where e->>'id' = msg3::text and (e->>'deleted')::boolean
                   and not (e->>'pinned')::boolean
                   and e->'pinnedByLabel' = 'null'::jsonb) then
    raise exception 'ASSERT: deleting a pinned message must unpin it: %', r;
  end if;

  -- Kick is instant for discussion too.
  perform pg_temp.act_as(owner);
  perform public.team_set_member(team, kicked, 'kick', null, 'beta');
  perform pg_temp.act_as(kicked);
  denied := false;
  begin perform public.team_discussion_list(team, null, 100, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: kicked member list must be rejected'; end if;
  denied := false;
  begin perform public.team_discussion_post(team, null, 'still here?', null, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: kicked member post must be rejected'; end if;

  -- RLS backstop: direct table reads are member-only, direct writes denied.
  perform pg_temp.act_as(outsider);
  select count(*) into n from public.team_discussion_messages where team_id = team;
  if n <> 0 then raise exception 'ASSERT: outsider must not read messages via RLS'; end if;
  perform pg_temp.act_as(viewer);
  select count(*) into n from public.team_discussion_messages where team_id = team;
  if n = 0 then raise exception 'ASSERT: member should read messages via RLS'; end if;
  denied := false;
  begin
    insert into public.team_discussion_messages (team_id, author, body)
    values (team, viewer, 'direct write');
  exception when others then denied := true; end;
  if not denied then raise exception 'ASSERT: direct message insert must be denied'; end if;

  -- Restore the flag default for any later assertions.
  perform pg_temp.act_as(admin);
  perform public.team_admin_set_flag(true, 'beta', '{}', 100);

  raise notice 'team_discussion assertions passed';
end $$;

rollback;
