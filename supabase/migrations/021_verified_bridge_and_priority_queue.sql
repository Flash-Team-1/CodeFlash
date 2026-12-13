-- CodeFlash premium: bridge paid-plan verification into premium benefits, and make the
-- moderation review queue serve verified publishers first (priority review).
--
-- Confirmed against the live project (jbfzbfwrljsmaflkelfv, 2026-12-13):
-- * store_publishers(id, handle, verified, verified_until, ...) is the paid-plan source.
-- * store_is_verified_now(uuid) already encodes verified + not expired.
-- * store_item_versions.submitter_id identifies who submitted a pending version.

begin;

-- A publisher counts as verified for premium benefits when EITHER their identity review
-- was approved (cf_verification_requests) OR their paid plan is currently verified in the
-- store schema. This keeps one source of truth per path and no mirroring job.
create or replace function public.cf_is_verified_publisher(p_user_id uuid)
returns boolean
language sql stable security definer
set search_path = public, pg_temp
as $$
    select public.store_is_verified_now(p_user_id)
        or exists (
            select 1 from public.cf_verification_requests r
            where r.user_id = p_user_id and r.status = 'approved'
        );
$$;

revoke all on function public.cf_is_verified_publisher(uuid) from public, anon;
grant execute on function public.cf_is_verified_publisher(uuid) to authenticated;

-- Priority review: pending versions from verified publishers (or holders of the
-- priority_review entitlement) sort before everyone else, oldest first within each tier.
-- Same signature/return shape as before; only the pending ordering changes.
create or replace function public.store_review_queue(p_limit integer default 50)
returns jsonb
language plpgsql
stable security definer
set search_path to 'public', 'pg_temp'
as $function$
declare pending jsonb; recent jsonb; cnt int;
begin
  perform store_private.require_admin();
  select count(*) into cnt from public.store_item_versions where status = 'pending';
  select coalesce(jsonb_agg(store_private.submission_json(x.id)
                 order by x.priority, x.created_at), '[]'::jsonb) into pending
    from (select v.id, v.created_at,
                 case when public.cf_has_premium_benefit(v.submitter_id, 'priority_review')
                      then 0 else 1 end as priority
          from public.store_item_versions v
          where v.status = 'pending'
          order by priority, v.created_at
          limit least(greatest(coalesce(p_limit, 50), 1), 200)) x;
  select coalesce(jsonb_agg(store_private.submission_json(x.id) order by x.reviewed_at desc), '[]'::jsonb) into recent
    from (select id, reviewed_at from public.store_item_versions where status in ('approved', 'rejected')
          order by reviewed_at desc nulls last limit 10) x;
  return jsonb_build_object('pending', pending, 'recent', recent, 'pendingCount', cnt);
end $function$;

commit;
