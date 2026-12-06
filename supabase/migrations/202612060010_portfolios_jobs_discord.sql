begin;
alter table public.community_posts add column portfolio_url text, add column portfolio_title text;
alter table public.community_posts add constraint portfolio_fields check((portfolio_url is null and portfolio_title is null) or (portfolio_url ~* '^https://[^[:space:]<>]+$' and char_length(portfolio_url)<=1000 and char_length(btrim(portfolio_title)) between 1 and 100 and media_path is null and media_kind is null));
grant select(portfolio_url,portfolio_title),insert(portfolio_url,portfolio_title),update(portfolio_url,portfolio_title) on public.community_posts to authenticated;
alter policy posts_add on public.community_posts with check(author=auth.uid() and devhub_private.community_active(auth.uid()) and not removed and portfolio_url is not null);
alter policy posts_edit on public.community_posts using(author=auth.uid() and devhub_private.community_active(auth.uid()) and not removed and portfolio_url is not null) with check(author=auth.uid() and devhub_private.community_active(auth.uid()) and not removed and portfolio_url is not null);
alter policy posts_read on public.community_posts using((not removed and portfolio_url is not null and devhub_private.community_can_see(author)) or public.community_is_staff());
alter policy reactions_add on public.community_reactions with check(user_id=auth.uid() and kind in('hype','repost') and devhub_private.community_post_visible(post_id));
create or replace function public.community_post_cards(profile_id uuid default null,post_ids uuid[] default null) returns jsonb language sql stable security invoker set search_path='' as $$
 select coalesce(jsonb_agg(to_jsonb(x) order by x.created_at desc,x.post_id desc),'[]'::jsonb) from (
 select p.id as post_id,p.author,p.body,p.portfolio_url,p.portfolio_title,p.media_path,p.media_kind,p.created_at,p.edited_at,p.views,
 a.display_name,a.roblox_username,a.roblox_verified,a.developer_badge,a.avatar_url,a.avatar_path,
 exists(select 1 from public.community_follows f where f.follower=auth.uid() and f.followed=p.author) following,
 0::bigint likes,
 (select count(*) from public.community_reactions r where r.post_id=p.id and r.kind='repost') reposts,
 (select count(*) from public.community_reactions r where r.post_id=p.id and r.kind='hype') hypes,
 (select coalesce(array_agg(r.kind),'{}'::text[]) from public.community_reactions r where r.post_id=p.id and r.user_id=auth.uid() and r.kind in('hype','repost')) my_reactions,
 (select count(*) from public.community_comments c where c.post_id=p.id) comments
 from (select * from public.community_posts where not removed and portfolio_url is not null and ((profile_id is not null and author=profile_id) or (post_ids is not null and id=any(post_ids[1:30]))) order by created_at desc,id desc limit 30) p join public.community_profiles a on a.id=p.author) x
$$;
create or replace function public.community_feed(q text default '',mode text default 'hype',before_time timestamptz default null,before_id uuid default null,page_size integer default 20)
returns table(post_id uuid,author uuid,body text,media_path text,media_kind text,created_at timestamptz,display_name text,roblox_username text,roblox_verified boolean,developer_badge boolean,avatar_url text,avatar_path text,likes bigint,reposts bigint,hypes bigint,my_reactions text[],score double precision)
language sql stable security invoker set search_path='' as $$
 with candidates as (select p.* from public.community_posts p where not p.removed and p.portfolio_url is not null
 and (coalesce(q,'')='' or to_tsvector('simple',p.body||' '||p.portfolio_title||' '||p.portfolio_url) @@ plainto_tsquery('simple',left(q,120)))
 and (before_time is null or (p.created_at,p.id)<(before_time,coalesce(before_id,'ffffffff-ffff-ffff-ffff-ffffffffffff'::uuid)))
 order by p.created_at desc,p.id desc limit (case when mode='hype' then 200 else least(greatest(page_size,1),30) end)),
 enriched as (select p.id,p.author,p.body,p.media_path,p.media_kind,p.created_at,a.display_name,a.roblox_username,a.roblox_verified,a.developer_badge,a.avatar_url,a.avatar_path,
 0::bigint likes,count(r.*) filter(where r.kind='repost') reposts,count(r.*) filter(where r.kind='hype') hypes,
 coalesce(array_agg(r.kind) filter(where r.user_id=auth.uid() and r.kind in('hype','repost')),'{}'::text[]) my_reactions,
 ((1+2*count(r.*) filter(where r.kind='repost')+4*count(r.*) filter(where r.kind='hype'))/power(2+greatest(0,extract(epoch from(now()-p.created_at))/3600),0.7))::double precision score
 from candidates p join public.community_profiles a on a.id=p.author left join public.community_reactions r on r.post_id=p.id
 group by p.id,p.author,p.body,p.media_path,p.media_kind,p.created_at,a.display_name,a.roblox_username,a.roblox_verified,a.developer_badge,a.avatar_url,a.avatar_path)
 select * from enriched order by case when mode='hype' then enriched.score end desc nulls last,enriched.created_at desc,enriched.id desc limit least(greatest(page_size,1),30)
$$;
create or replace function public.community_following_feed(q text default '',before_time timestamptz default null,before_id uuid default null) returns jsonb language sql stable security invoker set search_path='' as $$
 select public.community_post_cards(null,array(select p.id from public.community_posts p join public.community_follows f on f.followed=p.author where f.follower=auth.uid() and not p.removed and p.portfolio_url is not null and (coalesce(q,'')='' or to_tsvector('simple',p.body||' '||p.portfolio_title||' '||p.portfolio_url) @@ plainto_tsquery('simple',left(q,120))) and (before_time is null or (p.created_at,p.id)<(before_time,coalesce(before_id,'ffffffff-ffff-ffff-ffff-ffffffffffff'::uuid))) order by p.created_at desc,p.id desc limit 20))
$$;
create or replace function public.community_reposted(profile_id uuid) returns jsonb language sql stable security invoker set search_path='' as $$
 select public.community_post_cards(null,array(select r.post_id from public.community_reactions r join public.community_posts p on p.id=r.post_id where r.user_id=profile_id and r.kind='repost' and not p.removed and p.portfolio_url is not null and devhub_private.community_can_see(profile_id) order by r.created_at desc limit 30))
$$;
create table public.community_jobs(id uuid primary key default gen_random_uuid(),author uuid not null references public.community_profiles(id) on delete cascade,title text not null check(char_length(btrim(title)) between 3 and 100),body text not null check(char_length(btrim(body)) between 10 and 4000),specialty text not null check(char_length(specialty) between 1 and 40),payment text not null check(payment in ('Robux','USD','Negotiable')),budget text not null default '' check(char_length(budget)<=80),contact_url text not null check(contact_url ~* '^https://[^[:space:]<>]+$' and char_length(contact_url)<=1000),created_at timestamptz not null default now(),closed boolean not null default false);
alter table public.community_jobs enable row level security;
revoke all on public.community_jobs from public,anon,authenticated;
grant select,insert(author,title,body,specialty,payment,budget,contact_url),update(title,body,specialty,payment,budget,contact_url,closed),delete on public.community_jobs to authenticated;
create policy jobs_read on public.community_jobs for select to authenticated using(devhub_private.community_can_see(author) and (not closed or author=auth.uid()));
create policy jobs_add on public.community_jobs for insert to authenticated with check(author=auth.uid() and devhub_private.community_active(auth.uid()));
create policy jobs_edit on public.community_jobs for update to authenticated using(author=auth.uid() and devhub_private.community_active(auth.uid())) with check(author=auth.uid() and devhub_private.community_active(auth.uid()));
create policy jobs_delete on public.community_jobs for delete to authenticated using(author=auth.uid() and devhub_private.community_active(auth.uid()));
create index community_jobs_recent on public.community_jobs(created_at desc) where not closed;
create function devhub_private.community_job_limit() returns trigger language plpgsql security definer set search_path='' as $$
begin
 perform pg_advisory_xact_lock(hashtextextended(new.author::text||'jobs',0));
 if (select count(*) from public.community_jobs where author=new.author and not closed)>=10 then raise exception 'Maximum 10 active recruitments';end if;
 return new;
end $$;
revoke all on function devhub_private.community_job_limit() from public,anon,authenticated;
create trigger community_job_limit before insert on public.community_jobs for each row execute function devhub_private.community_job_limit();
alter table public.community_profiles add column discord_id text unique check(discord_id ~ '^[0-9]{16,22}$'),add column discord_username text check(char_length(discord_username)<=80);
grant select(discord_id,discord_username) on public.community_profiles to authenticated;
create table devhub_private.discord_link_states(state uuid primary key default gen_random_uuid(),uid uuid not null references public.community_profiles(id) on delete cascade,expires_at timestamptz not null default now()+interval '10 minutes');
alter table devhub_private.discord_link_states enable row level security;
revoke all on devhub_private.discord_link_states from public,anon,authenticated;
create function public.community_discord_start() returns uuid language plpgsql security definer set search_path='' as $$
declare s uuid;
begin
 if not devhub_private.community_active(auth.uid()) then raise exception 'Sign in required' using errcode='42501';end if;
 delete from devhub_private.discord_link_states where uid=auth.uid() or expires_at<now();
 insert into devhub_private.discord_link_states(uid) values(auth.uid()) returning state into s;return s;
end $$;
-- Privileged state redemption is restricted to the Edge Function service role.
create function public.community_discord_redeem(s uuid,discord_user_id text,discord_name text) returns boolean language plpgsql security definer set search_path='' as $$
declare person uuid;
begin
 delete from devhub_private.discord_link_states where state=s and expires_at>now() returning uid into person;
 if person is null then raise exception 'Invalid or expired link';end if;
 update public.community_profiles set discord_id=discord_user_id,discord_username=discord_name where id=person and (banned_until is null or banned_until<=now());
 return found;
end $$;
create function public.community_discord_unlink() returns boolean language plpgsql security definer set search_path='' as $$
begin
 if not devhub_private.community_active(auth.uid()) then raise exception 'Sign in required' using errcode='42501';end if;
 delete from devhub_private.discord_link_states where uid=auth.uid();
 update public.community_profiles set discord_id=null,discord_username=null where id=auth.uid();return true;
end $$;
revoke all on function public.community_discord_start(),public.community_discord_unlink(),public.community_discord_redeem(uuid,text,text) from public,anon,authenticated;
grant execute on function public.community_discord_start(),public.community_discord_unlink() to authenticated;
grant execute on function public.community_discord_redeem(uuid,text,text) to service_role;
commit;