do $$
begin
  if to_regprocedure('public.store_review_queue(integer)') is null then
    raise exception 'store_review_queue is missing';
  end if;
  if to_regprocedure('public.store_is_verified_now(uuid)') is null then
    raise exception 'store_is_verified_now is missing';
  end if;
  if not exists (select 1 from information_schema.columns
                 where table_schema='public' and table_name='store_item_versions'
                   and column_name='file_manifest') then
    raise exception 'Store submission fixture schema missing';
  end if;
  raise notice 'Verified priority-queue local database assertions passed.';
end $$;
