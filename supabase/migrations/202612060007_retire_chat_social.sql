begin;
-- Existing deployments must delete queued objects through the Storage API, not SQL.
create table if not exists devhub_private.dm_cleanup(name text primary key);
alter table devhub_private.dm_cleanup enable row level security;
revoke all on devhub_private.dm_cleanup from public,anon,authenticated;
lock table public.community_messages in access exclusive mode;
insert into devhub_private.dm_cleanup(name) select distinct o.name from storage.objects o where o.bucket_id='community-media' and exists(select 1 from public.community_messages m where m.media_path=o.name) and not exists(select 1 from public.community_posts p where p.media_path=o.name) and not exists(select 1 from public.community_profiles p where p.avatar_path=o.name or p.banner_path=o.name) on conflict do nothing;
drop policy if exists community_chat_media_read on storage.objects;
alter policy community_media_read on storage.objects using(bucket_id='community-media' and devhub_private.community_active(auth.uid()) and ((storage.foldername(name))[1]=auth.uid()::text or exists(select 1 from public.community_profiles p where p.avatar_path=storage.objects.name and devhub_private.community_can_see(p.id)) or exists(select 1 from public.community_posts p where p.media_path=storage.objects.name and devhub_private.community_post_visible(p.id))));
create or replace function devhub_private.community_owned_media_unused(object_name text) returns boolean language sql stable security definer set search_path='' as $$
select devhub_private.community_active(auth.uid()) and object_name like auth.uid()::text||'/%' and not exists(select 1 from public.community_posts where media_path=object_name) and not exists(select 1 from public.community_profiles where avatar_path=object_name or banner_path=object_name)
$$;
alter policy community_media_upload on storage.objects with check(bucket_id='community-media' and devhub_private.community_active(auth.uid()) and (storage.foldername(name))[1]=auth.uid()::text and name ~ '^[a-f0-9-]{36}/[a-f0-9-]{36}[.](webp|jpg|png|gif)$');
drop function public.community_chat_delta(uuid,uuid,text);
drop function public.community_chat_presence(uuid,uuid);
drop function public.community_presence(uuid,uuid,boolean);
drop function public.community_group_create(text,uuid[]);
drop function public.community_group_manage(uuid,uuid,text,text);
drop function devhub_private.community_chat_presence(uuid,uuid);
drop function devhub_private.community_presence(uuid,uuid,boolean);
drop function devhub_private.community_group_create(text,uuid[]);
drop function devhub_private.community_group_manage(uuid,uuid,text,text);
drop table public.community_message_reactions;
drop table public.community_messages;
drop function devhub_private.community_message_guard();
drop function devhub_private.community_message_visible(uuid);
drop table public.community_group_members;
drop table public.community_groups;
drop function devhub_private.community_group_keep_admin();
drop function devhub_private.community_in_group(uuid);
drop table devhub_private.chat_presence;
create table public.community_follows(follower uuid references public.community_profiles(id) on delete cascade,followed uuid references public.community_profiles(id) on delete cascade,created_at timestamptz not null default now(),primary key(follower,followed),check(follower<>followed));
create index community_followed_idx on public.community_follows(followed,follower);
alter table public.community_follows enable row level security;
revoke all on public.community_follows from public,anon,authenticated;
grant select,insert(follower,followed),delete on public.community_follows to authenticated;
create policy follows_read on public.community_follows for select to authenticated using(devhub_private.community_can_see(follower) and devhub_private.community_can_see(followed));
create policy follows_add on public.community_follows for insert to authenticated with check(follower=auth.uid() and devhub_private.community_can_see(followed));
create policy follows_remove on public.community_follows for delete to authenticated using(follower=auth.uid() and devhub_private.community_active(auth.uid()));
create or replace function devhub_private.community_block_cleanup() returns trigger language plpgsql security definer set search_path='' as $$
begin
 delete from public.community_friends where (sender=new.blocker and recipient=new.blocked) or (sender=new.blocked and recipient=new.blocker);
 delete from public.community_follows where (follower=new.blocker and followed=new.blocked) or (follower=new.blocked and followed=new.blocker);
 return new;
end $$;
create table devhub_private.post_views(post_id uuid references public.community_posts(id) on delete cascade,viewer uuid references public.community_profiles(id) on delete cascade,primary key(post_id,viewer));
alter table devhub_private.post_views enable row level security;
revoke all on devhub_private.post_views from public,anon,authenticated;
alter table public.community_posts add column views bigint not null default 0 check(views>=0);
grant select(views) on public.community_posts to authenticated;
create function devhub_private.community_record_views(ids uuid[]) returns jsonb language plpgsql security definer set search_path='' as $$
declare result jsonb;
begin
 if not devhub_private.community_active(auth.uid()) then raise exception 'Sign in required' using errcode='42501';end if;
 with inserted as (insert into devhub_private.post_views(post_id,viewer)
 select distinct p.id,auth.uid() from public.community_posts p where p.id=any(ids[1:20]) and p.author<>auth.uid() and devhub_private.community_post_visible(p.id) on conflict do nothing returning post_id)
 update public.community_posts p set views=p.views+1 from inserted i where p.id=i.post_id;
 select coalesce(jsonb_object_agg(p.id,p.views),'{}') into result from public.community_posts p where p.id=any(ids[1:20]) and devhub_private.community_post_visible(p.id);
 return result;
end $$;
create function public.community_record_views(ids uuid[]) returns jsonb language sql security invoker set search_path='' as $$select devhub_private.community_record_views(ids)$$;
create or replace function public.community_post_cards(profile_id uuid default null,post_ids uuid[] default null) returns jsonb language sql stable security invoker set search_path='' as $$
 select coalesce(jsonb_agg(to_jsonb(x) order by x.created_at desc,x.post_id desc),'[]'::jsonb) from (
 select p.id as post_id,p.author,p.body,p.media_path,p.media_kind,p.created_at,p.edited_at,p.views,
 a.display_name,a.roblox_username,a.roblox_verified,a.developer_badge,a.avatar_url,a.avatar_path,
 exists(select 1 from public.community_follows f where f.follower=auth.uid() and f.followed=p.author) following,
 (select count(*) from public.community_reactions r where r.post_id=p.id and r.kind='like') likes,
 (select count(*) from public.community_reactions r where r.post_id=p.id and r.kind='repost') reposts,
 (select count(*) from public.community_reactions r where r.post_id=p.id and r.kind='hype') hypes,
 (select coalesce(array_agg(r.kind),'{}'::text[]) from public.community_reactions r where r.post_id=p.id and r.user_id=auth.uid()) my_reactions,
 (select count(*) from public.community_comments c where c.post_id=p.id) comments
 from (select * from public.community_posts where not removed and ((profile_id is not null and author=profile_id) or (post_ids is not null and id=any(post_ids[1:30]))) order by created_at desc,id desc limit 30) p join public.community_profiles a on a.id=p.author) x
$$;
create function public.community_reposted(profile_id uuid) returns jsonb language sql stable security invoker set search_path='' as $$
 select public.community_post_cards(null, array(select r.post_id from public.community_reactions r join public.community_posts p on p.id=r.post_id where r.user_id=profile_id and r.kind='repost' and not p.removed and devhub_private.community_can_see(profile_id) order by r.created_at desc limit 30))
$$;
create function public.community_following_feed(q text default '',before_time timestamptz default null,before_id uuid default null) returns jsonb language sql stable security invoker set search_path='' as $$
 select public.community_post_cards(null,array(select p.id from public.community_posts p join public.community_follows f on f.followed=p.author where f.follower=auth.uid() and not p.removed and (coalesce(q,'')='' or to_tsvector('simple',p.body) @@ plainto_tsquery('simple',left(q,120))) and (before_time is null or (p.created_at,p.id)<(before_time,coalesce(before_id,'ffffffff-ffff-ffff-ffff-ffffffffffff'::uuid))) order by p.created_at desc,p.id desc limit 20))
$$;
create function public.community_follow_summary(profile_id uuid) returns jsonb language sql stable security invoker set search_path='' as $$
 select jsonb_build_object('followers',(select count(*) from public.community_follows where followed=profile_id),'following_count',(select count(*) from public.community_follows where follower=profile_id),'following',exists(select 1 from public.community_follows where follower=auth.uid() and followed=profile_id))
$$;
create function public.community_activity(since timestamptz default now()-interval '30 minutes') returns jsonb language sql stable security invoker set search_path='' as $$
 select jsonb_build_object('measured_at',now(),'posts',(select count(*) from public.community_posts p join public.community_follows f on f.followed=p.author where f.follower=auth.uid() and not p.removed and p.created_at>greatest(since,f.created_at,now()-interval '7 days')),'reviews',(select count(*) from public.community_reviews where target=auth.uid() and created_at>greatest(since,now()-interval '7 days')))
$$;
revoke all on function devhub_private.community_record_views(uuid[]),public.community_record_views(uuid[]),public.community_reposted(uuid),public.community_following_feed(text,timestamptz,uuid),public.community_follow_summary(uuid),public.community_activity(timestamptz) from public,anon,authenticated;
grant execute on function devhub_private.community_record_views(uuid[]),public.community_record_views(uuid[]),public.community_reposted(uuid),public.community_following_feed(text,timestamptz,uuid),public.community_follow_summary(uuid),public.community_activity(timestamptz) to authenticated;
create or replace function devhub_private.community_admin_metrics() returns jsonb language plpgsql stable security definer set search_path='' as $$
begin
 if auth.uid() is null or not public.community_is_staff() then raise exception 'Administrator required' using errcode='42501';end if;
 return jsonb_build_object('measured_at',now(),'database_bytes',pg_database_size(current_database()),'media_bytes',(select coalesce(sum(case when metadata->>'size' ~ '^[0-9]{1,15}$' then (metadata->>'size')::bigint else 0 end),0) from storage.objects where bucket_id='community-media'),'media_files',(select count(*) from storage.objects where bucket_id='community-media'),'users',(select count(*) from public.community_profiles),'posts',(select count(*) from public.community_posts where not removed),'comments',(select count(*) from public.community_comments),'reviews',(select count(*) from public.community_reviews),'reactions',(select count(*) from public.community_reactions),'followers',(select count(*) from public.community_follows),'views',(select coalesce(sum(views),0) from public.community_posts where not removed),'pending_reports',(select count(*) from public.community_reports where status='pending'),'posts_24h',(select count(*) from public.community_posts where not removed and created_at>now()-interval '24 hours'),'comments_24h',(select count(*) from public.community_comments where created_at>now()-interval '24 hours'));
end $$;
commit;