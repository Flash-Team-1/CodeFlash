-- CodeFlash verification: priority review. The moderation review queue serves
-- verified publishers' submissions first, oldest first within each tier.
--
-- Builds on the pre-existing CodeFlash Store schema (confirmed against the live
-- project jbfzbfwrljsmaflkelfv, 2026-12-13):
-- * store_publishers(id, handle, verified, verified_until, ...) is the
--   verification source; store_is_verified_now(uuid) encodes verified + not expired.
-- * store_item_versions.submitter_id identifies who submitted a pending version.
-- Same signature/return shape as the plain queue; only the pending ordering changes.

begin;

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
                 case when public.store_is_verified_now(v.submitter_id)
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
