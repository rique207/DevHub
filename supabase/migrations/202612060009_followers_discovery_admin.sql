begin;
create or replace function devhub_private.community_block_cleanup() returns trigger language plpgsql security definer set search_path='' as $$
begin
 delete from public.community_follows where (follower=new.blocker and followed=new.blocked) or (follower=new.blocked and followed=new.blocker);
 return new;
end $$;
create or replace function devhub_private.community_rate_limit() returns trigger language plpgsql security definer set search_path='' as $$
declare uid uuid; n bigint;
begin
 uid:=auth.uid();
 if uid is null then raise exception 'Sign in required';end if;
 perform pg_advisory_xact_lock(hashtextextended(uid::text||tg_table_name,0));
 if tg_table_name='community_posts' then
 select count(*) into n from public.community_posts where author=uid and created_at>now()-interval '1 hour';
 if n>=20 then raise exception 'Post limit reached';end if;
 elsif tg_table_name='community_reactions' then
 select count(*) into n from public.community_reactions where user_id=uid and created_at>now()-interval '1 hour';
 if n>=120 then raise exception 'Reaction limit reached';end if;
 elsif tg_table_name='community_reports' then
 select count(*) into n from public.community_reports where reporter=uid and created_at>now()-interval '1 day';
 if n>=10 then raise exception 'Report limit reached';end if;
 end if;
 return new;
end $$;
drop function public.community_accept_friend(uuid);
drop function devhub_private.community_can_dm(uuid);
drop table public.community_friends;
alter table public.community_follows add column admin_added boolean not null default false;
grant select(admin_added) on public.community_follows to authenticated;
create function public.community_discover(q text default '',page_offset integer default 0) returns jsonb language sql stable security invoker set search_path='' as $$
select coalesce(jsonb_agg(to_jsonb(d) order by d.rating_average desc nulls last,d.rating_count desc,d.display_name,d.id),'[]'::jsonb) from (
 select p.id,p.display_name,p.roblox_username,p.avatar_path,p.avatar_url,p.roblox_verified,p.developer_badge,p.specialties,
 (select avg(r.stars) from public.community_reviews r where r.target=p.id) rating_average,
 (select count(*) from public.community_reviews r where r.target=p.id) rating_count,
 exists(select 1 from public.community_follows f where f.follower=auth.uid() and f.followed=p.id) following
 from public.community_profiles p where p.id<>auth.uid() and (coalesce(btrim(q),'')='' or position(lower(left(btrim(q),120)) in lower(p.display_name))>0 or position(lower(left(btrim(q),120)) in lower(p.roblox_username))>0)
 order by rating_average desc nulls last,rating_count desc,p.display_name,p.id
 limit 30 offset least(greatest(coalesce(page_offset,0),0),10000)
) d
$$;
create function public.community_follow_list(profile_id uuid,direction text default 'followers',page_offset integer default 0) returns jsonb language sql stable security invoker set search_path='' as $$
select coalesce(jsonb_agg(to_jsonb(d) order by d.followed_at desc,d.id),'[]'::jsonb) from (
 select p.id,p.display_name,p.roblox_username,p.avatar_path,p.avatar_url,p.roblox_verified,p.developer_badge,p.specialties,f.created_at followed_at,f.admin_added,
 exists(select 1 from public.community_follows x where x.follower=auth.uid() and x.followed=p.id) following
 from public.community_follows f join public.community_profiles p on p.id=case when direction='followers' then f.follower else f.followed end
 where devhub_private.community_can_see(profile_id) and ((direction='followers' and f.followed=profile_id) or (direction='following' and f.follower=profile_id))
 order by f.created_at desc,p.id limit 30 offset least(greatest(coalesce(page_offset,0),0),10000)
) d
$$;
create function devhub_private.community_admin_follow_search(q text default '',target_id uuid default null,only_followers boolean default false,page_offset integer default 0) returns jsonb language plpgsql stable security definer set search_path='' as $$
declare result jsonb;
begin
 if auth.uid() is null or not public.community_is_staff() then raise exception 'Administrator required' using errcode='42501';end if;
 select coalesce(jsonb_agg(to_jsonb(d) order by d.display_name,d.id),'[]'::jsonb) into result from (
 select p.id,p.display_name,p.roblox_username,p.roblox_verified,p.developer_badge,
 exists(select 1 from public.community_follows f where f.follower=p.id and f.followed=target_id) follows_target,
 (select count(*) from public.community_follows f where f.followed=p.id) followers,
 (p.banned_until is not null and p.banned_until>now()) suspended
 from public.community_profiles p where (target_id is null or p.id<>target_id)
 and (not only_followers or exists(select 1 from public.community_follows f where f.follower=p.id and f.followed=target_id))
 and (coalesce(btrim(q),'')='' or position(lower(left(btrim(q),120)) in lower(p.display_name))>0 or position(lower(left(btrim(q),120)) in lower(p.roblox_username))>0)
 order by p.display_name,p.id limit 30 offset least(greatest(coalesce(page_offset,0),0),10000)
 ) d;
 return result;
end $$;
create function public.community_admin_follow_search(q text default '',target_id uuid default null,only_followers boolean default false,page_offset integer default 0) returns jsonb language sql stable security invoker set search_path='' as $$select devhub_private.community_admin_follow_search(q,target_id,only_followers,page_offset)$$;
create function devhub_private.community_admin_follow(target_id uuid,follower_id uuid,operation text) returns jsonb language plpgsql security definer set search_path='' as $$
declare changed integer; total bigint;
begin
 if auth.uid() is null or not public.community_is_staff() then raise exception 'Administrator required' using errcode='42501';end if;
 if target_id is null or follower_id is null or target_id=follower_id or operation not in ('add','remove') then raise exception 'Invalid follower operation';end if;
 if not exists(select 1 from public.community_profiles where id=target_id) or not exists(select 1 from public.community_profiles where id=follower_id) then raise exception 'User unavailable';end if;
 if operation='add' then
 if not devhub_private.community_active(target_id) or not devhub_private.community_active(follower_id) or exists(select 1 from public.community_blocks where (blocker=target_id and blocked=follower_id) or (blocker=follower_id and blocked=target_id)) then raise exception 'Cannot add blocked or suspended accounts';end if;
 insert into public.community_follows(follower,followed,admin_added) values(follower_id,target_id,true) on conflict do nothing;
 else delete from public.community_follows where follower=follower_id and followed=target_id;
 end if;
 get diagnostics changed=row_count;
 if changed>0 then insert into public.community_moderation_log(moderator,target,action,reason) values(auth.uid(),target_id,'follow_'||operation,'Follower account: '||follower_id::text);end if;
 select count(*) into total from public.community_follows where followed=target_id;
 return jsonb_build_object('changed',changed>0,'followers',total,'following',operation='add');
end $$;
create function public.community_admin_follow(target_id uuid,follower_id uuid,operation text) returns jsonb language sql security invoker set search_path='' as $$select devhub_private.community_admin_follow(target_id,follower_id,operation)$$;
revoke all on function public.community_discover(text,integer),public.community_follow_list(uuid,text,integer),devhub_private.community_admin_follow_search(text,uuid,boolean,integer),public.community_admin_follow_search(text,uuid,boolean,integer),devhub_private.community_admin_follow(uuid,uuid,text),public.community_admin_follow(uuid,uuid,text) from public,anon,authenticated;
grant execute on function public.community_discover(text,integer),public.community_follow_list(uuid,text,integer),devhub_private.community_admin_follow_search(text,uuid,boolean,integer),public.community_admin_follow_search(text,uuid,boolean,integer),devhub_private.community_admin_follow(uuid,uuid,text),public.community_admin_follow(uuid,uuid,text) to authenticated;
commit;