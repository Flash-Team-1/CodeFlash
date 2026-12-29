-- Local History attribution: team_history_list now also returns the author's
-- current team role, so every shared version in the merged Local History sheet
-- shows avatar + name + role + time without a second members round-trip.
-- (The client falls back to the members list on servers without this, so the
-- app does not depend on it; apply with the next migration batch.)
create or replace function public.team_history_list(
  p_project uuid, p_path text, p_limit integer default 50, p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
declare team uuid := public.team_project_team(p_project);
begin
  if team is null then raise exception 'project_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(team, 'viewer', p_edition);
  return coalesce((select jsonb_agg(x order by (x->>'id')::bigint desc) from (
    select jsonb_build_object('id', h.id, 'author', h.author, 'handle', sp.handle,
      'displayName', sp.display_name, 'avatarUrl', sp.avatar_url,
      'role', tm.role,
      'fileVersion', h.file_version, 'sizeChars', char_length(h.content),
      'createdAt', h.created_at) x
    from public.team_history h
    left join public.store_publishers sp on sp.id = h.author
    left join public.team_members tm on tm.team_id = team and tm.user_id = h.author
    where h.project_id = p_project and h.path = p_path
    order by h.id desc limit least(greatest(coalesce(p_limit, 50), 1), 200)) s), '[]'::jsonb);
end $$;
