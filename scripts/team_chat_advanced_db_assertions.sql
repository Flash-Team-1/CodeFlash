-- Assertions for 029_team_chat_advanced.sql, run by local-db.yml against a
-- disposable local Supabase, AFTER team_discussion_db_assertions.sql in the
-- same database. Uses its own fixture users/team (7777.../a*) so the files
-- cannot interfere. Exercises attachment storage policies + register/list/
-- delete, read receipts, edit history (author/admin only), filtered search,
-- and outsider/kicked/suspended/stable denial. Everything runs in one
-- transaction that rolls back, so it is also safe against a live project.
-- Any failed expectation raises.

begin;

insert into auth.users (id, email) values
  ('77777777-7777-7777-7777-777777777771', 'aowner@test.local'),
  ('77777777-7777-7777-7777-777777777772', 'aeditor@test.local'),
  ('77777777-7777-7777-7777-777777777773', 'aviewer@test.local'),
  ('77777777-7777-7777-7777-777777777774', 'aoutsider@test.local'),
  ('77777777-7777-7777-7777-777777777775', 'aadmin@test.local'),
  ('77777777-7777-7777-7777-777777777776', 'akicked@test.local')
on conflict (id) do nothing;
insert into public.store_publishers (id, handle, display_name, verified) values
  ('77777777-7777-7777-7777-777777777771', 'aowner', 'A Owner', true),
  ('77777777-7777-7777-7777-777777777772', 'aeditor', 'A Editor', false),
  ('77777777-7777-7777-7777-777777777773', 'aviewer', 'A Viewer', false),
  ('77777777-7777-7777-7777-777777777774', 'aoutsider', 'A Outsider', false),
  ('77777777-7777-7777-7777-777777777775', 'aadmin', 'A Admin', false),
  ('77777777-7777-7777-7777-777777777776', 'akicked', 'A Kicked', false)
on conflict (id) do nothing;
insert into public.store_admins (user_id) values
  ('77777777-7777-7777-7777-777777777775') on conflict do nothing;

create or replace function pg_temp.act_as(p_user uuid) returns void
language plpgsql as $$
begin
  perform set_config('request.jwt.claims',
    json_build_object('sub', p_user::text, 'role', 'authenticated')::text, true);
  perform set_config('role', 'authenticated', true);
end $$;

do $$
declare
  owner uuid := '77777777-7777-7777-7777-777777777771';
  editor uuid := '77777777-7777-7777-7777-777777777772';
  viewer uuid := '77777777-7777-7777-7777-777777777773';
  outsider uuid := '77777777-7777-7777-7777-777777777774';
  admin uuid := '77777777-7777-7777-7777-777777777775';
  kicked uuid := '77777777-7777-7777-7777-777777777776';
  team uuid; invite uuid; msg1 uuid; msg2 uuid; msg3 uuid;
  att uuid; att2 uuid; path1 text; r jsonb; denied boolean; n integer;
begin
  perform pg_temp.act_as(admin);
  perform public.team_admin_set_flag(true, 'beta', '{}', 100);

  perform pg_temp.act_as(owner);
  team := (public.team_create('Advanced Chat', null, 'beta')->>'id')::uuid;
  invite := (public.team_invite_username(team, 'aeditor', 'editor', 'beta')->>'inviteId')::uuid;
  perform pg_temp.act_as(editor);
  perform public.team_respond_invite(invite, true, 'beta');
  perform pg_temp.act_as(owner);
  invite := (public.team_invite_username(team, 'aviewer', 'viewer', 'beta')->>'inviteId')::uuid;
  perform pg_temp.act_as(viewer);
  perform public.team_respond_invite(invite, true, 'beta');
  perform pg_temp.act_as(owner);
  invite := (public.team_invite_username(team, 'aadmin', 'admin', 'beta')->>'inviteId')::uuid;
  perform pg_temp.act_as(admin);
  perform public.team_respond_invite(invite, true, 'beta');
  perform pg_temp.act_as(owner);
  invite := (public.team_invite_username(team, 'akicked', 'viewer', 'beta')->>'inviteId')::uuid;
  perform pg_temp.act_as(kicked);
  perform public.team_respond_invite(invite, true, 'beta');

  -- Editor posts a message with a code fence; owner posts + pins another.
  perform pg_temp.act_as(editor);
  msg1 := (public.team_discussion_post(team, null,
    E'the Needle fix is 100% ready\n```kotlin\nval x = 1\n```', null, 'beta')->>'id')::uuid;
  perform pg_temp.act_as(owner);
  msg2 := (public.team_discussion_post(team, null, 'release notes', null, 'beta')->>'id')::uuid;
  perform public.team_discussion_pin(msg2, true, 'beta');
  perform pg_temp.act_as(viewer);
  msg3 := (public.team_discussion_post(team, null, 'needle from viewer', null, 'beta')->>'id')::uuid;

  -- Storage insert policy: only the message author may upload into
  -- {team}/{message}/...; viewer and outsider are refused by RLS.
  path1 := team::text || '/' || msg1::text || '/Main.kt';
  perform pg_temp.act_as(viewer);
  denied := false;
  begin
    insert into storage.objects (bucket_id, name, owner, metadata)
    values ('team-chat-attachments', path1, viewer, '{"size": 5}'::jsonb);
  exception when others then denied := true; end;
  if not denied then raise exception 'ASSERT: viewer upload into author message must be denied'; end if;
  perform pg_temp.act_as(outsider);
  denied := false;
  begin
    insert into storage.objects (bucket_id, name, owner, metadata)
    values ('team-chat-attachments', path1, outsider, '{"size": 5}'::jsonb);
  exception when others then denied := true; end;
  if not denied then raise exception 'ASSERT: outsider upload must be denied'; end if;
  perform pg_temp.act_as(editor);
  insert into storage.objects (bucket_id, name, owner, metadata)
  values ('team-chat-attachments', path1, editor, '{"size": 123}'::jsonb);

  -- Register: size comes from the stored object, not the client's claim.
  r := public.team_discussion_attachment_register(
    msg1, 'Main.kt', 'text/x-kotlin', 999, 'beta');
  att := (r->>'id')::uuid;
  if (r->>'sizeBytes')::bigint <> 123 or r->>'storagePath' <> path1 then
    raise exception 'ASSERT: register must store object size/path: %', r;
  end if;
  -- Registering an object that was never uploaded is refused.
  denied := false;
  begin
    perform public.team_discussion_attachment_register(
      msg1, 'Ghost.kt', 'text/plain', 10, 'beta');
  exception when others then denied := true; end;
  if not denied then raise exception 'ASSERT: register without object must be rejected'; end if;
  -- Only the author registers attachments on a message.
  perform pg_temp.act_as(viewer);
  denied := false;
  begin
    perform public.team_discussion_attachment_register(
      msg1, 'Main.kt', 'text/plain', 123, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: non-author register must be rejected'; end if;

  -- Members list + read the object; outsiders get neither.
  r := public.team_discussion_attachments_list(team, msg1, 500, 'beta');
  if jsonb_array_length(r) <> 1 or r->0->>'fileName' <> 'Main.kt' then
    raise exception 'ASSERT: attachment list mismatch: %', r;
  end if;
  select count(*) into n from storage.objects
   where bucket_id = 'team-chat-attachments' and name = path1;
  if n <> 1 then raise exception 'ASSERT: member should read attachment object via RLS'; end if;
  perform pg_temp.act_as(outsider);
  denied := false;
  begin perform public.team_discussion_attachments_list(team, null, 500, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: outsider attachment list must be rejected'; end if;
  select count(*) into n from storage.objects
   where bucket_id = 'team-chat-attachments' and name = path1;
  if n <> 0 then raise exception 'ASSERT: outsider must not read attachment object via RLS'; end if;

  -- Edit history: previous bodies recorded, author/admin only.
  perform pg_temp.act_as(editor);
  perform public.team_discussion_edit(msg1, 'second version', 'beta');
  perform public.team_discussion_edit(msg1, 'third version', 'beta');
  r := public.team_discussion_edit_history(msg1, 'beta');
  if jsonb_array_length(r) <> 2
     or r->0->>'previousBody' not like 'the Needle fix%'
     or r->1->>'previousBody' <> 'second version' then
    raise exception 'ASSERT: edit history mismatch: %', r;
  end if;
  perform pg_temp.act_as(viewer);
  denied := false;
  begin perform public.team_discussion_edit_history(msg1, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: viewer edit history must be rejected'; end if;
  select count(*) into n from public.team_discussion_message_edits
   where message_id = msg1;
  if n <> 0 then raise exception 'ASSERT: viewer must not read edit history via RLS'; end if;
  perform pg_temp.act_as(admin);
  r := public.team_discussion_edit_history(msg1, 'beta');
  if jsonb_array_length(r) <> 2 then
    raise exception 'ASSERT: admin edit history mismatch: %', r;
  end if;

  -- Search filters: text (case-insensitive, wildcards literal), author,
  -- pinned only, has-code. msg1 was edited to 'third version', so search
  -- the current bodies.
  perform pg_temp.act_as(viewer);
  r := public.team_discussion_search(team, 'NEEDLE', null, false, false, null, 50, 'beta');
  if jsonb_array_length(r) <> 1 or r->0->>'id' <> msg3::text then
    raise exception 'ASSERT: text search mismatch: %', r;
  end if;
  r := public.team_discussion_search(team, null, owner, false, false, null, 50, 'beta');
  if jsonb_array_length(r) <> 1 or r->0->>'id' <> msg2::text then
    raise exception 'ASSERT: author search mismatch: %', r;
  end if;
  r := public.team_discussion_search(team, null, null, true, false, null, 50, 'beta');
  if jsonb_array_length(r) <> 1 or r->0->>'id' <> msg2::text
     or not (r->0->>'pinned')::boolean then
    raise exception 'ASSERT: pinned search mismatch: %', r;
  end if;
  perform pg_temp.act_as(editor);
  perform public.team_discussion_edit(msg1,
    E'with code\n```kotlin\nval y = 2\n```', 'beta');
  perform pg_temp.act_as(viewer);
  r := public.team_discussion_search(team, null, null, false, true, null, 50, 'beta');
  if jsonb_array_length(r) <> 1 or r->0->>'id' <> msg1::text
     or (r->0->>'attachmentCount')::int <> 1 then
    raise exception 'ASSERT: has-code search mismatch: %', r;
  end if;
  r := public.team_discussion_search(team, '%', null, false, false, null, 50, 'beta');
  if jsonb_array_length(r) <> 0 then
    raise exception 'ASSERT: %% must be a literal, not a wildcard: %', r;
  end if;
  -- Stable edition denied while the flag audience is beta.
  denied := false;
  begin perform public.team_discussion_search(team, null, null, false, false, null, 50, 'stable');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: stable search must be rejected while audience=beta'; end if;

  -- Read receipts: active members with markers; suspended excluded.
  perform public.team_discussion_mark_read(team, 'beta');
  perform pg_temp.act_as(editor);
  r := public.team_discussion_read_receipts(team, 'beta');
  if not exists (select 1 from jsonb_array_elements(r) e
                 where e->>'userId' = viewer::text
                   and e->'lastReadAt' <> 'null'::jsonb) then
    raise exception 'ASSERT: viewer receipt missing: %', r;
  end if;
  if not exists (select 1 from jsonb_array_elements(r) e
                 where e->>'userId' = kicked::text) then
    raise exception 'ASSERT: kicked member should appear before the kick: %', r;
  end if;
  perform pg_temp.act_as(owner);
  perform public.team_set_member(team, viewer, 'suspend', null, 'beta');
  r := public.team_discussion_read_receipts(team, 'beta');
  if exists (select 1 from jsonb_array_elements(r) e
             where e->>'userId' = viewer::text) then
    raise exception 'ASSERT: suspended member must be excluded from receipts: %', r;
  end if;
  perform public.team_set_member(team, viewer, 'unsuspend', null, 'beta');

  -- Attachment delete: viewer refused; author deletes; admin deletes a
  -- second attachment's metadata.
  perform pg_temp.act_as(viewer);
  denied := false;
  begin perform public.team_discussion_attachment_delete(att, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: viewer attachment delete must be rejected'; end if;
  perform pg_temp.act_as(editor);
  insert into storage.objects (bucket_id, name, owner, metadata)
  values ('team-chat-attachments',
          team::text || '/' || msg1::text || '/Notes.txt', editor,
          '{"size": 7}'::jsonb);
  att2 := (public.team_discussion_attachment_register(
    msg1, 'Notes.txt', 'text/plain', 7, 'beta')->>'id')::uuid;
  perform public.team_discussion_attachment_delete(att, 'beta');
  -- Direct object deletion is blocked by Storage's protect_delete trigger
  -- (the client deletes through the Storage API, where the delete policy
  -- applies), so assert the policy exists instead of deleting here.
  if not exists (select 1 from pg_policies
                 where schemaname = 'storage' and tablename = 'objects'
                   and policyname = 'team_chat_attachments_delete'
                   and cmd = 'DELETE') then
    raise exception 'ASSERT: storage delete policy missing';
  end if;
  perform pg_temp.act_as(admin);
  perform public.team_discussion_attachment_delete(att2, 'beta');
  r := public.team_discussion_attachments_list(team, msg1, 500, 'beta');
  if jsonb_array_length(r) <> 0 then
    raise exception 'ASSERT: attachments should be gone: %', r;
  end if;

  -- Kick is instant for every advanced-chat surface.
  perform pg_temp.act_as(owner);
  perform public.team_set_member(team, kicked, 'kick', null, 'beta');
  perform pg_temp.act_as(kicked);
  denied := false;
  begin perform public.team_discussion_search(team, null, null, false, false, null, 50, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: kicked search must be rejected'; end if;
  denied := false;
  begin perform public.team_discussion_read_receipts(team, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: kicked receipts must be rejected'; end if;
  denied := false;
  begin perform public.team_discussion_attachments_list(team, null, 500, 'beta');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'ASSERT: kicked attachment list must be rejected'; end if;

  perform pg_temp.act_as(admin);
  perform public.team_admin_set_flag(true, 'beta', '{}', 100);

  raise notice 'team_chat_advanced assertions passed';
end $$;

rollback;
