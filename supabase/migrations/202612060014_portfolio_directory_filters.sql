begin;
CREATE OR REPLACE FUNCTION public.community_portfolio_directory_filtered(q text DEFAULT ''::text, following_only boolean DEFAULT false, page_offset integer DEFAULT 0, selected_areas text[] DEFAULT '{}'::text[], sort_mode text DEFAULT 'famous'::text)
 RETURNS jsonb
 LANGUAGE sql
 STABLE
 SET search_path TO ''
AS $function$
with candidates as (
 select p.id as post_id,p.author,p.body,p.portfolio_url,p.portfolio_title,p.created_at,p.edited_at,p.views,
 a.display_name,a.roblox_username,a.roblox_verified,a.developer_badge,a.avatar_url,a.avatar_path,a.specialties,
 rating.rating_average,rating.rating_count,
 (select count(*) from public.community_follows f where f.followed=p.author) followers,
 exists(select 1 from public.community_follows f where f.follower=auth.uid() and f.followed=p.author) following,
 (select count(*) from public.community_reactions r where r.post_id=p.id and r.kind='repost') reposts,
 (select count(*) from public.community_reactions r where r.post_id=p.id and r.kind='hype') hypes,
 (select coalesce(array_agg(r.kind),'{}'::text[]) from public.community_reactions r where r.post_id=p.id and r.user_id=auth.uid() and r.kind in('hype','repost')) my_reactions
 from public.community_posts p join public.community_profiles a on a.id=p.author
 left join lateral (select avg(stars) rating_average,count(*) rating_count from public.community_reviews where target=p.author) rating on true
 where auth.uid() is not null and not p.removed and p.portfolio_url is not null and devhub_private.community_can_see(p.author)
 and (not following_only or exists(select 1 from public.community_follows f where f.follower=auth.uid() and f.followed=p.author))
 and (coalesce(cardinality(selected_areas),0)=0 or a.specialties && selected_areas)
 and (coalesce(btrim(q),'')='' or position(lower(left(btrim(q),120)) in lower(concat_ws(' ',a.display_name,a.roblox_username,p.body,p.portfolio_title,p.portfolio_url)))>0)
), ranked as (
 select c.*,row_number() over(order by
 case when sort_mode='recent' then coalesce(edited_at,created_at) end desc nulls last,
 case when sort_mode='popular' then hypes+reposts end desc nulls last,
 case when sort_mode='popular' then views end desc nulls last,
 case when sort_mode='rated' then rating_average end desc nulls last,
 case when sort_mode='rated' then rating_count end desc nulls last,
 case when sort_mode='views' then views end desc nulls last,
 case when coalesce(sort_mode,'famous') not in ('recent','popular','rated','views') then followers end desc nulls last,
 followers desc,rating_count desc,rating_average desc nulls last,display_name,author,post_id) as position
 from candidates c
)
select coalesce(jsonb_agg(to_jsonb(d)-'position' order by d.position),'[]'::jsonb) from (
 select * from ranked order by position limit 20 offset least(greatest(coalesce(page_offset,0),0),10000)
) d
$function$
;
revoke all on function public.community_portfolio_directory_filtered(text,boolean,integer,text[],text) from public,anon,authenticated;
grant execute on function public.community_portfolio_directory_filtered(text,boolean,integer,text[],text) to authenticated;
commit;
