-- CodeFlash advanced team chat, on top of 026_team_discussion.sql:
-- file attachments in a private Storage bucket, per-member read receipts,
-- message edit history, and filtered message search.
--
-- Same design rules as 025/026, enforced HERE, not in the client:
-- * Every RPC first checks the `team_collaboration` flag + the caller's live
--   role via team_require_role (42501 on failure). Kicked/suspended members
--   lose access on the next call because membership is read live.
-- * Attachments live in the PRIVATE bucket `team-chat-attachments` under
--   {teamId}/{messageId}/{filename}. Storage RLS parses the team (and, for
--   writes, the message) out of the path: active members of that team may
--   read; only the message's author may upload/replace; the author or an
--   Owner/Admin may delete. As with the table RLS in 025, Storage cannot see
--   the edition claim, so the flag backstop is team_rls_visible (flag on for
--   an audience the caller satisfies); the RPC layer is the strict gate.
--   There is no public URL: reads go through signed URLs or an authed GET.
-- * Attachment metadata is registered by RPC only after the object exists
--   in Storage, so a row can never point at nothing; the size stored is the
--   object's real size when Storage reports one. Caps: 25 MiB per file
--   (also the bucket limit), 10 attachments per message.
-- * Edit history records the PREVIOUS body on every real edit (the 026
--   team_discussion_edit is recreated with the same signature/behaviour
--   plus the history insert). History is readable by the message author or
--   an Owner/Admin only — never by other members — in both the RPC and RLS.
-- * Read receipts expose each ACTIVE member's last_read_at (the marker
--   team_discussion_mark_read already maintains); who read a given message
--   is last_read_at >= the message's created_at. Kicked/suspended members
--   are excluded.
-- * Search is member-only, excludes deleted messages, and filters by text
--   (case-insensitive substring, LIKE wildcards escaped), author, pinned
--   only, and has-code (body contains a ``` fence).

begin;

-- -------------------------------------------------------------- tables ----
create table if not exists public.team_discussion_attachments (
  id uuid primary key default gen_random_uuid(),
  message_id uuid not null
    references public.team_discussion_messages(id) on delete cascade,
  team_id uuid not null references public.teams(id) on delete cascade,
  uploader uuid not null references auth.users(id) on delete cascade,
  storage_path text not null unique,
  file_name text not null check (char_length(file_name) between 1 and 200),
  content_type text not null default 'application/octet-stream'
    check (char_length(content_type) between 1 and 120),
  size_bytes bigint not null check (size_bytes between 1 and 26214400),
  created_at timestamptz not null default clock_timestamp()
);
create index if not exists team_discussion_attachments_message_idx
  on public.team_discussion_attachments (message_id, created_at);
create index if not exists team_discussion_attachments_team_idx
  on public.team_discussion_attachments (team_id, created_at desc);

create table if not exists public.team_discussion_message_edits (
  id bigint generated always as identity primary key,
  message_id uuid not null
    references public.team_discussion_messages(id) on delete cascade,
  team_id uuid not null references public.teams(id) on delete cascade,
  editor uuid not null references auth.users(id) on delete cascade,
  previous_body text not null check (char_length(previous_body) between 1 and 8000),
  edited_at timestamptz not null default clock_timestamp()
);
create index if not exists team_discussion_message_edits_message_idx
  on public.team_discussion_message_edits (message_id, edited_at, id);

-- ----------------------------------------------------------------- RLS ----
alter table public.team_discussion_attachments enable row level security;
alter table public.team_discussion_message_edits enable row level security;

drop policy if exists team_discussion_attachments_read
  on public.team_discussion_attachments;
create policy team_discussion_attachments_read
  on public.team_discussion_attachments
  for select to authenticated using (public.team_rls_visible(team_id));

-- Edit history: author or Owner/Admin of the team, nobody else.
drop policy if exists team_discussion_message_edits_read
  on public.team_discussion_message_edits;
create policy team_discussion_message_edits_read
  on public.team_discussion_message_edits
  for select to authenticated using (
    public.team_rls_visible(team_id)
    and (exists (select 1 from public.team_discussion_messages m
                 where m.id = message_id and m.author = auth.uid())
         or public.team_role_rank(public.team_my_role(team_id))
            >= public.team_role_rank('admin')));
-- No INSERT/UPDATE/DELETE policies: writes go through the RPCs below.

-- Realtime for attachments (clients refresh the chat); edit history stays
-- off the publication because it is author/admin-only.
do $$
begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime') then
    begin
      execute 'alter publication supabase_realtime add table public.team_discussion_attachments';
    exception when duplicate_object then null;
    end;
  end if;
end $$;

-- ------------------------------------------------------------- storage ----
insert into storage.buckets (id, name, public, file_size_limit)
values ('team-chat-attachments', 'team-chat-attachments', false, 26214400)
on conflict (id) do update
  set public = false, file_size_limit = 26214400;

-- Path segment parsers: {teamId}/{messageId}/{filename}. Anything that is
-- not exactly that shape (or not a UUID) yields null, which every policy
-- below treats as "no access" instead of erroring on a cast.
create or replace function public.team_chat_path_segment(p_name text, p_index integer)
returns uuid language sql immutable as $$
  select case
    when (string_to_array(coalesce(p_name, ''), '/'))[p_index]
         ~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$'
    then (string_to_array(p_name, '/'))[p_index]::uuid
  end
$$;

-- True when the caller may write the object at this path: the message in
-- segment 2 belongs to the team in segment 1, is not deleted, and the
-- caller is its author and still an active, flag-allowed member.
create or replace function public.team_chat_attachment_writable(p_name text)
returns boolean language sql stable security definer
set search_path = public, pg_temp
as $$
  select exists (
    select 1 from public.team_discussion_messages m
    where m.id = public.team_chat_path_segment(p_name, 2)
      and m.team_id = public.team_chat_path_segment(p_name, 1)
      and m.author = auth.uid()
      and m.deleted_at is null
      and array_length(string_to_array(p_name, '/'), 1) = 3
      and public.team_rls_visible(m.team_id))
$$;

drop policy if exists team_chat_attachments_read on storage.objects;
create policy team_chat_attachments_read on storage.objects
  for select to authenticated
  using (bucket_id = 'team-chat-attachments'
         and public.team_rls_visible(public.team_chat_path_segment(name, 1)));

drop policy if exists team_chat_attachments_insert on storage.objects;
create policy team_chat_attachments_insert on storage.objects
  for insert to authenticated
  with check (bucket_id = 'team-chat-attachments'
              and public.team_chat_attachment_writable(name));

-- Upsert (x-upsert retry of the same file) needs UPDATE as well.
drop policy if exists team_chat_attachments_update on storage.objects;
create policy team_chat_attachments_update on storage.objects
  for update to authenticated
  using (bucket_id = 'team-chat-attachments'
         and public.team_chat_attachment_writable(name))
  with check (bucket_id = 'team-chat-attachments'
              and public.team_chat_attachment_writable(name));

-- Author, or Owner/Admin moderating (mirrors message delete).
drop policy if exists team_chat_attachments_delete on storage.objects;
create policy team_chat_attachments_delete on storage.objects
  for delete to authenticated
  using (bucket_id = 'team-chat-attachments'
         and public.team_rls_visible(public.team_chat_path_segment(name, 1))
         and exists (
           select 1 from public.team_discussion_messages m
           where m.id = public.team_chat_path_segment(name, 2)
             and m.team_id = public.team_chat_path_segment(name, 1)
             and (m.author = auth.uid()
                  or public.team_role_rank(
                       public.team_my_role(m.team_id))
                     >= public.team_role_rank('admin'))));

-- ------------------------------------------------------------- helpers ----
create or replace function public.team_discussion_attachment_json(
  a public.team_discussion_attachments)
returns jsonb language sql immutable as $$
  select jsonb_build_object(
    'id', a.id, 'messageId', a.message_id, 'teamId', a.team_id,
    'uploader', a.uploader, 'storagePath', a.storage_path,
    'fileName', a.file_name, 'contentType', a.content_type,
    'sizeBytes', a.size_bytes, 'createdAt', a.created_at)
$$;

-- One message in the same shape team_discussion_list (026) returns, plus
-- attachmentCount. Used by search; the list RPC keeps its own inline copy.
create or replace function public.team_discussion_message_json(
  m public.team_discussion_messages)
returns jsonb language sql stable security definer
set search_path = public, pg_temp
as $$
  select jsonb_build_object(
    'id', m.id, 'teamId', m.team_id, 'projectId', m.project_id,
    'author', m.author, 'handle', sp.handle,
    'displayName', sp.display_name, 'avatarUrl', sp.avatar_url,
    'verified', public.store_is_verified_now(m.author),
    'role', mem.role, 'label', mem.label, 'color', mem.color,
    'body', case when m.deleted_at is not null then '' else m.body end,
    'replyTo', m.reply_to,
    'replyAuthorLabel', case when rm.id is null then null
      else coalesce(rsp.display_name, rsp.handle, rmem.label) end,
    'replyBody', case when rm.id is null then null
      when rm.deleted_at is not null then '' else rm.body end,
    'edited', m.edited_at is not null,
    'deleted', m.deleted_at is not null,
    'pinned', m.pinned_at is not null,
    'pinnedByLabel', case when m.pinned_at is null then null
      else coalesce(psp.display_name, psp.handle, pmem.label) end,
    'createdAt', m.created_at,
    'mine', m.author = auth.uid(),
    'attachmentCount', (select count(*) from public.team_discussion_attachments a
                        where a.message_id = m.id),
    'reactions', coalesce((
      select jsonb_agg(jsonb_build_object(
               'emoji', r.emoji, 'count', r.cnt, 'mine', r.mine)
               order by r.emoji)
      from (select emoji, count(*) as cnt,
                   bool_or(user_id = auth.uid()) as mine
            from public.team_discussion_reactions
            where message_id = m.id group by emoji) r), '[]'::jsonb))
  from (select 1) one
  left join public.store_publishers sp on sp.id = m.author
  left join public.team_members mem
    on mem.team_id = m.team_id and mem.user_id = m.author
  left join public.team_discussion_messages rm on rm.id = m.reply_to
  left join public.store_publishers rsp on rsp.id = rm.author
  left join public.team_members rmem
    on rmem.team_id = rm.team_id and rmem.user_id = rm.author
  left join public.store_publishers psp on psp.id = m.pinned_by
  left join public.team_members pmem
    on pmem.team_id = m.team_id and pmem.user_id = m.pinned_by
$$;

-- ---------------------------------------------------------------- RPCs ----
-- Register metadata for an object the author already uploaded to
-- {teamId}/{messageId}/{p_file_name}. The object must exist; re-registering
-- the same path (upload retry) updates size/type instead of duplicating.
create or replace function public.team_discussion_attachment_register(
  p_message uuid, p_file_name text, p_content_type text,
  p_size_bytes bigint, p_edition text default 'stable')
returns jsonb language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
  msg public.team_discussion_messages%rowtype;
  path text; object_size bigint; att public.team_discussion_attachments%rowtype;
  existing integer;
begin
  select * into msg from public.team_discussion_messages where id = p_message;
  if not found then raise exception 'message_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(msg.team_id, 'viewer', p_edition);
  if msg.author <> auth.uid() then
    raise exception 'team_forbidden' using errcode = '42501';
  end if;
  if msg.deleted_at is not null then
    raise exception 'message_deleted' using errcode = '55000';
  end if;
  if p_file_name is null or char_length(p_file_name) not between 1 and 200
     or p_file_name like '%/%' or p_file_name in ('.', '..') then
    raise exception 'bad_file_name' using errcode = '22023';
  end if;
  if p_size_bytes is null or p_size_bytes not between 1 and 26214400 then
    raise exception 'bad_size' using errcode = '22023';
  end if;
  path := msg.team_id::text || '/' || msg.id::text || '/' || p_file_name;
  select nullif(o.metadata->>'size', '')::bigint into object_size
    from storage.objects o
   where o.bucket_id = 'team-chat-attachments' and o.name = path;
  if not found then
    raise exception 'attachment_object_missing' using errcode = 'P0002';
  end if;
  select count(*) into existing from public.team_discussion_attachments
   where message_id = p_message and storage_path <> path;
  if existing >= 10 then
    raise exception 'too_many_attachments' using errcode = '22023';
  end if;
  insert into public.team_discussion_attachments
    (message_id, team_id, uploader, storage_path, file_name, content_type, size_bytes)
  values (p_message, msg.team_id, auth.uid(), path, p_file_name,
          coalesce(nullif(btrim(coalesce(p_content_type, '')), ''),
                   'application/octet-stream'),
          coalesce(object_size, p_size_bytes))
  on conflict (storage_path) do update
    set content_type = excluded.content_type,
        size_bytes = excluded.size_bytes
  returning * into att;
  perform public.team_log(msg.team_id, 'discussion_attachment',
    jsonb_build_object('messageId', p_message, 'attachmentId', att.id,
                       'fileName', p_file_name));
  return public.team_discussion_attachment_json(att);
end $$;

-- Attachments of one message (p_message set) or the team's latest
-- (p_message null), newest first either way; clients group by messageId.
create or replace function public.team_discussion_attachments_list(
  p_team uuid, p_message uuid default null, p_limit integer default 500,
  p_edition text default 'stable')
returns jsonb language plpgsql stable security definer
set search_path = public, pg_temp
as $$
declare lim integer := least(greatest(coalesce(p_limit, 500), 1), 1000);
begin
  perform public.team_require_role(p_team, 'viewer', p_edition);
  if p_message is not null and not exists (
       select 1 from public.team_discussion_messages
        where id = p_message and team_id = p_team) then
    raise exception 'message_not_found' using errcode = 'P0002';
  end if;
  return coalesce((
    select jsonb_agg(public.team_discussion_attachment_json(a)
                     order by a.created_at desc, a.id desc)
    from (select * from public.team_discussion_attachments
           where team_id = p_team
             and (p_message is null or message_id = p_message)
           order by created_at desc, id desc limit lim) a),
    '[]'::jsonb);
end $$;

-- Delete the metadata row (author or Owner/Admin). The client deletes the
-- Storage object first (same author/admin rule in the delete policy); the
-- returned storagePath lets it retry that half if it failed.
create or replace function public.team_discussion_attachment_delete(
  p_attachment uuid, p_edition text default 'stable')
returns jsonb language plpgsql security definer
set search_path = public, pg_temp
as $$
declare att public.team_discussion_attachments%rowtype; my text;
begin
  select * into att from public.team_discussion_attachments
   where id = p_attachment;
  if not found then
    raise exception 'attachment_not_found' using errcode = 'P0002';
  end if;
  my := public.team_require_role(att.team_id, 'viewer', p_edition);
  if att.uploader <> auth.uid()
     and public.team_role_rank(my) < public.team_role_rank('admin') then
    raise exception 'team_forbidden' using errcode = '42501';
  end if;
  delete from public.team_discussion_attachments where id = p_attachment;
  perform public.team_log(att.team_id, 'discussion_attachment_delete',
    jsonb_build_object('messageId', att.message_id, 'attachmentId', att.id));
  return jsonb_build_object('ok', true, 'id', att.id,
                            'storagePath', att.storage_path);
end $$;

-- Who has read up to when: every ACTIVE member with their read marker
-- (null = never marked read). A member has read a message when
-- lastReadAt >= the message's createdAt.
create or replace function public.team_discussion_read_receipts(
  p_team uuid, p_edition text default 'stable')
returns jsonb language plpgsql stable security definer
set search_path = public, pg_temp
as $$
begin
  perform public.team_require_role(p_team, 'viewer', p_edition);
  return coalesce((
    select jsonb_agg(x order by x->>'label') from (
      select jsonb_build_object(
        'userId', mem.user_id, 'handle', sp.handle,
        'displayName', sp.display_name, 'avatarUrl', sp.avatar_url,
        'role', mem.role, 'label', mem.label,
        'verified', public.store_is_verified_now(mem.user_id),
        'lastReadAt', r.last_read_at,
        'mine', mem.user_id = auth.uid()) as x
      from public.team_members mem
      left join public.store_publishers sp on sp.id = mem.user_id
      left join public.team_discussion_reads r
        on r.team_id = mem.team_id and r.user_id = mem.user_id
      where mem.team_id = p_team and mem.status = 'active') s),
    '[]'::jsonb);
end $$;

-- 026's edit, recreated identically except it records the previous body.
create or replace function public.team_discussion_edit(
  p_message uuid, p_body text, p_edition text default 'stable')
returns jsonb language plpgsql security definer
set search_path = public, pg_temp
as $$
declare msg public.team_discussion_messages%rowtype;
begin
  select * into msg from public.team_discussion_messages where id = p_message;
  if not found then raise exception 'message_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(msg.team_id, 'viewer', p_edition);
  if msg.author <> auth.uid() then
    raise exception 'team_forbidden' using errcode = '42501';
  end if;
  if msg.deleted_at is not null then
    raise exception 'message_deleted' using errcode = '55000';
  end if;
  if p_body is null or btrim(p_body) = '' or char_length(p_body) > 8000 then
    raise exception 'bad_body' using errcode = '22023';
  end if;
  if p_body <> msg.body then
    insert into public.team_discussion_message_edits
      (message_id, team_id, editor, previous_body)
    values (p_message, msg.team_id, auth.uid(), msg.body);
    update public.team_discussion_messages
       set body = p_body, edited_at = clock_timestamp() where id = p_message;
  end if;
  return jsonb_build_object('ok', true, 'id', p_message);
end $$;

-- Previous bodies, oldest first. Author or Owner/Admin only.
create or replace function public.team_discussion_edit_history(
  p_message uuid, p_edition text default 'stable')
returns jsonb language plpgsql stable security definer
set search_path = public, pg_temp
as $$
declare msg public.team_discussion_messages%rowtype; my text;
begin
  select * into msg from public.team_discussion_messages where id = p_message;
  if not found then raise exception 'message_not_found' using errcode = 'P0002'; end if;
  my := public.team_require_role(msg.team_id, 'viewer', p_edition);
  if msg.author <> auth.uid()
     and public.team_role_rank(my) < public.team_role_rank('admin') then
    raise exception 'team_forbidden' using errcode = '42501';
  end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
             'id', e.id, 'messageId', e.message_id, 'editor', e.editor,
             'previousBody', e.previous_body, 'editedAt', e.edited_at)
             order by e.edited_at, e.id)
    from public.team_discussion_message_edits e
    where e.message_id = p_message), '[]'::jsonb);
end $$;

-- Filtered search over the team's messages (deleted excluded), newest
-- first. p_project null searches every scope (team channel + projects);
-- set, it searches only that project's channel. p_query is a plain
-- case-insensitive substring (wildcards escaped), null/blank = no text
-- filter. Results carry the list shape plus attachmentCount.
create or replace function public.team_discussion_search(
  p_team uuid, p_query text default null, p_author uuid default null,
  p_pinned_only boolean default false, p_has_code boolean default false,
  p_project uuid default null, p_limit integer default 50,
  p_edition text default 'stable')
returns jsonb language plpgsql stable security definer
set search_path = public, pg_temp
as $$
declare
  lim integer := least(greatest(coalesce(p_limit, 50), 1), 200);
  needle text := nullif(btrim(coalesce(p_query, '')), '');
begin
  perform public.team_require_role(p_team, 'viewer', p_edition);
  if p_project is not null
     and public.team_project_team(p_project) is distinct from p_team then
    raise exception 'project_not_found' using errcode = 'P0002';
  end if;
  return coalesce((
    select jsonb_agg(public.team_discussion_message_json(m)
                     order by m.created_at desc, m.id desc)
    from (select * from public.team_discussion_messages
           where team_id = p_team and deleted_at is null
             and (p_project is null or project_id = p_project)
             and (p_author is null or author = p_author)
             and (not coalesce(p_pinned_only, false) or pinned_at is not null)
             and (not coalesce(p_has_code, false) or body like '%```%')
             and (needle is null or body ilike
                    '%' || replace(replace(replace(needle,
                      '\', '\\'), '%', '\%'), '_', '\_') || '%'
                    escape '\')
           order by created_at desc, id desc limit lim) m),
    '[]'::jsonb);
end $$;

-- ------------------------------------------------------------ grants ------
revoke all on public.team_discussion_attachments,
  public.team_discussion_message_edits from anon, authenticated;
grant select on public.team_discussion_attachments,
  public.team_discussion_message_edits to authenticated;

commit;
