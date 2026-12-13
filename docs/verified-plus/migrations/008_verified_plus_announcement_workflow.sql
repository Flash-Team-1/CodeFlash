-- Verified+ migration 008: publisher announcement activation and schedule safety.
begin;

create or replace function public.cf_set_publisher_announcement_active(
    p_announcement_id uuid, p_active boolean
)
returns boolean language plpgsql security definer
set search_path = public, pg_temp
as $announcement_active$
declare v_count integer;
begin
    if auth.uid() is null then
        raise exception 'authentication_required' using errcode = '42501';
    end if;
    if not public.cf_has_publisher_entitlement(auth.uid(), 'publisher_announcements') then
        raise exception 'publisher_announcements_entitlement_required' using errcode = '42501';
    end if;

    if p_active then
        update public.cf_publisher_announcements
           set published_at = coalesce(published_at, now()),
               disabled_at = null,
               updated_at = now()
         where id = p_announcement_id
           and publisher_id = auth.uid()
           and (scheduled_at is null or scheduled_at <= now());
    else
        update public.cf_publisher_announcements
           set disabled_at = now(), updated_at = now()
         where id = p_announcement_id and publisher_id = auth.uid();
    end if;
    get diagnostics v_count = row_count;
    if p_active and v_count = 0 and exists (
        select 1 from public.cf_publisher_announcements
         where id = p_announcement_id and publisher_id = auth.uid()
           and scheduled_at > now()
    ) then
        raise exception 'announcement_is_scheduled_for_future' using errcode = '22023';
    end if;
    return v_count = 1;
end;
$announcement_active$;

revoke all on function public.cf_set_publisher_announcement_active(uuid,boolean) from public;
grant execute on function public.cf_set_publisher_announcement_active(uuid,boolean) to authenticated;

commit;
