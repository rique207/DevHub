begin;
create unique index community_one_active_portfolio_per_profile on public.community_posts(author) where portfolio_url is not null and not removed;
alter policy comments_create on public.community_comments with check(false);
alter policy comments_read on public.community_comments using(false);
create function public.community_portfolio_directory(q text default '',following_only boolean default false,page_offset integer default 0) returns jsonb language sql stable security invoker set search_path='' as $$
 select coalesce(jsonb_agg(to_jsonb(d) order by d.rating_average desc nulls last,d.rating_count desc,d.display_name,d.author,d.post_id),'[]'::jsonb) from (
 select p.id as post_id,p.author,p.body,p.portfolio_url,p.portfolio_title,p.created_at,p.edited_at,p.views,
 a.display_name,a.roblox_username,a.roblox_verified,a.developer_badge,a.avatar_url,a.avatar_path,
 rating.rating_average,rating.rating_count,
 exists(select 1 from public.community_follows f where f.follower=auth.uid() and f.followed=p.author) following,
 (select count(*) from public.community_reactions r where r.post_id=p.id and r.kind='repost') reposts,
 (select count(*) from public.community_reactions r where r.post_id=p.id and r.kind='hype') hypes,
 (select coalesce(array_agg(r.kind),'{}'::text[]) from public.community_reactions r where r.post_id=p.id and r.user_id=auth.uid() and r.kind in('hype','repost')) my_reactions
 from public.community_posts p join public.community_profiles a on a.id=p.author
 left join lateral (select avg(stars) rating_average,count(*) rating_count from public.community_reviews where target=p.author) rating on true
 where not p.removed and p.portfolio_url is not null and devhub_private.community_can_see(p.author)
 and (not following_only or exists(select 1 from public.community_follows f where f.follower=auth.uid() and f.followed=p.author))
 and (coalesce(btrim(q),'')='' or position(lower(left(btrim(q),120)) in lower(concat_ws(' ',a.display_name,a.roblox_username,p.body,p.portfolio_title,p.portfolio_url)))>0)
 order by rating.rating_average desc nulls last,rating.rating_count desc,a.display_name,p.author,p.id limit 20 offset least(greatest(coalesce(page_offset,0),0),10000)
 ) d
$$;
revoke all on function public.community_portfolio_directory(text,boolean,integer) from public,anon,authenticated;
grant execute on function public.community_portfolio_directory(text,boolean,integer) to authenticated;
commit;