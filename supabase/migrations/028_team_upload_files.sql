-- 028: chunked team project upload + create-op content.
--
-- Sharing a whole project in one RPC payload timed out / was rejected for
-- real projects, so nothing ever reached the team. The client now creates
-- the project empty and uploads files in small batches through
-- team_upload_files; every batch is role-checked (editor+) like every other
-- team RPC, upserts the file rows, records history, and appends a create
-- op carrying the content so peers already in the editor materialize the
-- file with its text, not an empty shell. team_file_op's create op now
-- carries content too, for the same reason.

begin;

create or replace function public.team_upload_files(
  p_project uuid, p_files jsonb default '[]'::jsonb, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  team uuid := public.team_project_team(p_project);
  f jsonb; v_path text; v_content text; v_version bigint; v_count integer := 0;
begin
  if team is null then raise exception 'project_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(team, 'editor', p_edition);
  for f in select * from jsonb_array_elements(coalesce(p_files, '[]'::jsonb)) loop
    v_path := f->>'path';
    v_content := coalesce(f->>'content', '');
    if v_path is null or trim(v_path) = '' or v_path like '%..%' then
      continue;
    end if;
    insert into public.team_files (project_id, path, content, version, updated_by)
    values (p_project, v_path, v_content, 0, auth.uid())
    on conflict (project_id, path) do update
      set content = excluded.content,
          version = public.team_files.version + 1,
          updated_by = auth.uid(), updated_at = now()
    returning version into v_version;
    insert into public.team_history (project_id, path, author, content, file_version)
    values (p_project, v_path, auth.uid(), v_content, v_version);
    insert into public.team_ops (project_id, path, author, file_version, kind, op)
    values (p_project, v_path, auth.uid(), v_version, 'create',
            jsonb_build_object('content', v_content));
    v_count := v_count + 1;
  end loop;
  return jsonb_build_object('uploaded', v_count,
    'lastSeq', coalesce((select max(seq) from public.team_ops where project_id = p_project), 0));
end $$;

revoke all on function public.team_upload_files(uuid, jsonb, text) from public;
grant execute on function public.team_upload_files(uuid, jsonb, text) to authenticated;

-- Create ops carry their content so a peer's editor writes the real text.
create or replace function public.team_file_op(
  p_project uuid, p_kind text, p_path text, p_new_path text default null,
  p_content text default '', p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare team uuid := public.team_project_team(p_project); new_seq bigint;
begin
  if team is null then raise exception 'project_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(team, 'editor', p_edition);
  if p_kind = 'create' then
    insert into public.team_files (project_id, path, content, version, updated_by)
    values (p_project, p_path, coalesce(p_content, ''), 0, auth.uid())
    on conflict (project_id, path) do update
      set content = excluded.content, updated_by = auth.uid(), updated_at = now();
    insert into public.team_history (project_id, path, author, content, file_version)
    values (p_project, p_path, auth.uid(), coalesce(p_content, ''), 0);
  elsif p_kind = 'delete' then
    delete from public.team_files where project_id = p_project and path = p_path;
  elsif p_kind = 'rename' then
    if p_new_path is null or trim(p_new_path) = '' then
      raise exception 'bad_path' using errcode = '22023';
    end if;
    update public.team_files set path = p_new_path, updated_by = auth.uid(), updated_at = now()
     where project_id = p_project and path = p_path;
    update public.team_comments set path = p_new_path
     where project_id = p_project and path = p_path;
  else
    raise exception 'bad_kind' using errcode = '22023';
  end if;
  insert into public.team_ops (project_id, path, author, kind, op)
  values (p_project, p_path, auth.uid(), p_kind,
          jsonb_build_object('newPath', p_new_path, 'content', coalesce(p_content, '')))
  returning seq into new_seq;
  perform public.team_log(team, 'file_' || p_kind,
    jsonb_build_object('projectId', p_project, 'path', p_path, 'newPath', p_new_path));
  return jsonb_build_object('seq', new_seq);
end $$;

commit;
