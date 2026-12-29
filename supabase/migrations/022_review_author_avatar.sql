-- CodeFlash: reviewer profile pictures in store_item_reviews.
--
-- The client now reads `authorAvatarUrl` on every review (and falls back to
-- initials when it is absent). The live store_item_reviews definition is not
-- in this repo, so this migration patches it in place, guarded:
--   * already returns authorAvatarUrl  -> no-op;
--   * builds each review with jsonb_build_object('authorHandle', <alias>.<col>, ...)
--     and store_publishers has an avatar_url column
--     -> inserts 'authorAvatarUrl', <alias>.avatar_url right after that pair;
--   * anything else -> raises, changing nothing, so a human patches the real
--     definition instead of this guessing at it.
-- No table, policy or data changes. RLS untouched: the function keeps its
-- existing security mode, grants and search_path (only its body text changes).
--
-- Verification after applying (coordinator, once reconnected):
--   select pg_get_functiondef('public.store_item_reviews(text,text,integer,integer)'::regprocedure);
--   -- and call the RPC for an item with reviews: every review object carries
--   -- authorAvatarUrl (the publisher row's avatar_url, null when none).

begin;

do $$
declare
    fn regprocedure;
    def text;
    patched text;
begin
    select p.oid::regprocedure into fn
    from pg_proc p
    join pg_namespace n on n.oid = p.pronamespace
    where n.nspname = 'public' and p.proname = 'store_item_reviews'
    limit 1;

    if fn is null then
        raise exception 'store_item_reviews not found; nothing patched';
    end if;

    def := pg_get_functiondef(fn);

    if def like '%authorAvatarUrl%' then
        raise notice 'store_item_reviews already returns authorAvatarUrl; no-op';
        return;
    end if;

    if not exists (
        select 1 from information_schema.columns
        where table_schema = 'public' and table_name = 'store_publishers'
          and column_name = 'avatar_url'
    ) then
        raise exception 'store_publishers.avatar_url not found; patch store_item_reviews manually';
    end if;

    -- 'authorHandle', <alias>.<column>,  ->  same pair + 'authorAvatarUrl', <alias>.avatar_url,
    patched := regexp_replace(
        def,
        '(''authorHandle''\s*,\s*([A-Za-z_][A-Za-z0-9_]*)\.[A-Za-z_][A-Za-z0-9_]*\s*,)',
        '\1 ''authorAvatarUrl'', \2.avatar_url,',
        'g'
    );

    if patched = def then
        raise exception 'store_item_reviews shape not recognised; patch it manually to add authorAvatarUrl';
    end if;

    execute patched;
    raise notice 'store_item_reviews patched to return authorAvatarUrl';
end $$;

commit;
