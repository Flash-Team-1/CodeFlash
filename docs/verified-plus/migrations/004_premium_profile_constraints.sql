-- Premium profile constraints. Apply after Verified+ migrations 001–003.

begin;

do $$
begin
    if not exists (select 1 from pg_constraint where conname = 'cf_publisher_profile_theme_check'
        and conrelid = 'public.cf_publisher_profiles'::regclass) then
        alter table public.cf_publisher_profiles add constraint cf_publisher_profile_theme_check
            check (theme_key in ('default','midnight','ocean','sunset','forest','neon'));
    end if;
    if not exists (select 1 from pg_constraint where conname = 'cf_publisher_profile_bio_length_check'
        and conrelid = 'public.cf_publisher_profiles'::regclass) then
        alter table public.cf_publisher_profiles add constraint cf_publisher_profile_bio_length_check
            check (bio is null or length(bio) <= 500);
    end if;
    if not exists (select 1 from pg_constraint where conname = 'cf_publisher_profile_banner_length_check'
        and conrelid = 'public.cf_publisher_profiles'::regclass) then
        alter table public.cf_publisher_profiles add constraint cf_publisher_profile_banner_length_check
            check (banner_url is null or length(banner_url) <= 2000);
    end if;
    if not exists (select 1 from pg_constraint where conname = 'cf_publisher_profile_portfolio_slug_check'
        and conrelid = 'public.cf_publisher_profiles'::regclass) then
        alter table public.cf_publisher_profiles add constraint cf_publisher_profile_portfolio_slug_check
            check (portfolio_slug is null or portfolio_slug ~ '^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$');
    end if;
    if not exists (select 1 from pg_constraint where conname = 'cf_publisher_profile_portfolio_visible_check'
        and conrelid = 'public.cf_publisher_profiles'::regclass) then
        alter table public.cf_publisher_profiles add constraint cf_publisher_profile_portfolio_visible_check
            check (not portfolio_visible or portfolio_slug is not null);
    end if;
    if not exists (select 1 from pg_constraint where conname = 'cf_publisher_profile_skills_check'
        and conrelid = 'public.cf_publisher_profiles'::regclass) then
        alter table public.cf_publisher_profiles add constraint cf_publisher_profile_skills_check
            check (cardinality(skills) <= 20 and array_position(skills, '') is null);
    end if;
    if not exists (select 1 from pg_constraint where conname = 'cf_publisher_profile_external_links_check'
        and conrelid = 'public.cf_publisher_profiles'::regclass) then
        alter table public.cf_publisher_profiles add constraint cf_publisher_profile_external_links_check
            check (
                case when jsonb_typeof(external_links) = 'array'
                    then jsonb_array_length(external_links) <= 10
                    else false
                end
            );
    end if;
end;
$$;

commit;
