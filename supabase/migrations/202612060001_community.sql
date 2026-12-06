-- DevHub community: secure by default, no email or secrets in public profiles.
begin;
create table public.community_profiles (
 id uuid primary key references auth.users(id) on delete cascade,
 roblox_id text not null unique check (roblox_id ~ '^[0-9]{1,20}$'),
 roblox_username text not null check (char_length(roblox_username) between 1 and 32),
 roblox_verified boolean not null default false,
 developer_badge boolean not null default false,
 display_name text not null check (char_length(display_name) between 1 and 60),
 bio text not null default '' check (char_length(bio)<=500),
 specialties text[] not null default '{}' check (cardinality(specialties)<=16 and octet_length(specialties::text)<=1000),
 avatar_url text not null default '' check (avatar_url='' or avatar_url ~ '^https://[a-zA-Z0-9.-]+\.rbxcdn\.com/'),
 avatar_path text check (avatar_path is null or avatar_path like id::text||'/%'),
 banned_until timestamptz,
 created_at timestamptz not null default now()
);
create table public.community_staff (
 id uuid primary key references auth.users(id) on delete cascade
);
create table public.community_blocks (
 blocker uuid not null references public.community_profiles(id) on delete cascade,
 blocked uuid not null references public.community_profiles(id) on delete cascade,
 created_at timestamptz not null default now(),
 primary key(blocker,blocked), check(blocker<>blocked)
);
create table public.community_posts (
 id uuid primary key default gen_random_uuid(),
 author uuid not null references public.community_profiles(id) on delete cascade,
 body text not null default '' check (char_length(body)<=1000),
 media_path text check(media_path is null or media_path like author::text||'/%'),
 media_kind text check(media_kind in ('image','gif')),
 created_at timestamptz not null default now(),
 removed boolean not null default false,
 check ((media_path is null)=(media_kind is null)),
 check (length(btrim(body))>0 or media_path is not null)
);
create index community_posts_time on public.community_posts(created_at desc,id);
create index community_posts_author on public.community_posts(author,created_at desc);
create index community_posts_search on public.community_posts using gin(to_tsvector('simple'::regconfig,body));
create index community_profiles_name on public.community_profiles(lower(roblox_username));
create table public.community_reactions (
 post_id uuid not null references public.community_posts(id) on delete cascade,
 user_id uuid not null references public.community_profiles(id) on delete cascade,
 kind text not null check(kind in ('like','repost','hype')),
 created_at timestamptz not null default now(),
 primary key(post_id,user_id,kind)
);
create index community_reactions_user on public.community_reactions(user_id,created_at desc);
create table public.community_friends (
 sender uuid not null references public.community_profiles(id) on delete cascade,
 recipient uuid not null references public.community_profiles(id) on delete cascade,
 status text not null default 'pending' check(status in ('pending','accepted')),
 created_at timestamptz not null default now(),
 primary key(sender,recipient), check(sender<>recipient)
);
create unique index community_friend_pair on public.community_friends(least(sender,recipient),greatest(sender,recipient));
create index community_friends_recipient on public.community_friends(recipient);
create table public.community_messages (
 id uuid primary key default gen_random_uuid(),
 sender uuid not null references public.community_profiles(id) on delete cascade,
 recipient uuid not null references public.community_profiles(id) on delete cascade,
 body text not null default '' check(char_length(body)<=2000),
 media_path text check(media_path is null or media_path like sender::text||'/%'),
 media_kind text check(media_kind in ('image','gif')),
 created_at timestamptz not null default now(),
 check(sender<>recipient), check((media_path is null)=(media_kind is null)),
 check(length(btrim(body))>0 or media_path is not null)
);
create index community_messages_pair on public.community_messages(sender,recipient,created_at desc,id);
create index community_messages_inbox on public.community_messages(recipient,created_at desc);
create table public.community_reports (
 id uuid primary key default gen_random_uuid(),
 reporter uuid not null references public.community_profiles(id) on delete cascade,
 target uuid not null references public.community_profiles(id) on delete cascade,
 post_id uuid references public.community_posts(id) on delete set null,
 reason text not null check(reason in ('spam','harassment','scam','sexual_content','other')),
 details text not null default '' check(char_length(details)<=1000),
 status text not null default 'pending' check(status in ('pending','reviewed','dismissed')),
 created_at timestamptz not null default now(),
 check(reporter<>target)
);
create index community_reports_queue on public.community_reports(status,created_at);
create table public.community_moderation_log (
 id bigint generated always as identity primary key,
 moderator uuid not null,
 target uuid not null,
 action text not null,
 reason text not null,
 created_at timestamptz not null default now()
);
-- Keep helper functions independent of caller-controlled search_path and RLS recursion.
create function public.community_active(uid uuid) returns boolean language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.community_profiles p where p.id=uid and (p.banned_until is null or p.banned_until<=now()))
$$;
create function public.community_is_staff() returns boolean language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.community_staff where id=auth.uid())
$$;
create function public.community_can_see(other uuid) returns boolean language sql stable security definer set search_path='' as $$
 select public.community_active(auth.uid()) and public.community_active(other) and not exists(
 select 1 from public.community_blocks b where (b.blocker=auth.uid() and b.blocked=other) or (b.blocked=auth.uid() and b.blocker=other))
$$;
create function public.community_post_visible(pid uuid) returns boolean language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.community_posts p where p.id=pid and not p.removed and public.community_can_see(p.author))
$$;
create function public.community_can_dm(other uuid) returns boolean language sql stable security definer set search_path='' as $$
 select public.community_can_see(other) and exists(select 1 from public.community_friends f where f.status='accepted' and ((f.sender=auth.uid() and f.recipient=other) or (f.recipient=auth.uid() and f.sender=other)))
$$;
alter table public.community_profiles enable row level security;
alter table public.community_staff enable row level security;
alter table public.community_blocks enable row level security;
alter table public.community_posts enable row level security;
alter table public.community_reactions enable row level security;
alter table public.community_friends enable row level security;
alter table public.community_messages enable row level security;
alter table public.community_reports enable row level security;
alter table public.community_moderation_log enable row level security;
-- Users cannot write identities, badges, bans, timestamps, authors or staff privileges.
revoke all on public.community_profiles,public.community_staff,public.community_blocks,public.community_posts,public.community_reactions,public.community_friends,public.community_messages,public.community_reports,public.community_moderation_log from anon,authenticated;
grant select on public.community_profiles to authenticated;
grant update(display_name,bio,specialties,avatar_path) on public.community_profiles to authenticated;
grant select on public.community_blocks to authenticated;
grant insert(blocker,blocked),delete on public.community_blocks to authenticated;
grant select on public.community_posts to authenticated;
grant insert(author,body,media_path,media_kind),update(body),delete on public.community_posts to authenticated;
grant select on public.community_reactions to authenticated;
grant insert(post_id,user_id,kind),delete on public.community_reactions to authenticated;
grant select on public.community_friends to authenticated;
grant insert(sender,recipient),delete on public.community_friends to authenticated;
grant select on public.community_messages to authenticated;
grant insert(sender,recipient,body,media_path,media_kind) on public.community_messages to authenticated;
grant select on public.community_reports to authenticated;
grant insert(reporter,target,post_id,reason,details) on public.community_reports to authenticated;
grant select on public.community_moderation_log to authenticated;
create policy profile_read on public.community_profiles for select to authenticated using (id=auth.uid() or public.community_can_see(id) or public.community_is_staff());
create policy profile_edit on public.community_profiles for update to authenticated using(id=auth.uid() and public.community_active(auth.uid())) with check(id=auth.uid() and public.community_active(auth.uid()));
create policy blocks_read on public.community_blocks for select to authenticated using(blocker=auth.uid());
create policy blocks_add on public.community_blocks for insert to authenticated with check(blocker=auth.uid() and public.community_active(auth.uid()));
create policy blocks_remove on public.community_blocks for delete to authenticated using(blocker=auth.uid());
create policy posts_read on public.community_posts for select to authenticated using((not removed and public.community_can_see(author)) or public.community_is_staff());
create policy posts_add on public.community_posts for insert to authenticated with check(author=auth.uid() and public.community_active(auth.uid()) and not removed);
create policy posts_edit on public.community_posts for update to authenticated using(author=auth.uid() and public.community_active(auth.uid()) and not removed) with check(author=auth.uid() and public.community_active(auth.uid()) and not removed);
create policy posts_delete on public.community_posts for delete to authenticated using(author=auth.uid() and public.community_active(auth.uid()));
create policy reactions_read on public.community_reactions for select to authenticated using(public.community_post_visible(post_id) and public.community_can_see(user_id));
create policy reactions_add on public.community_reactions for insert to authenticated with check(user_id=auth.uid() and public.community_post_visible(post_id));
create policy reactions_delete on public.community_reactions for delete to authenticated using(user_id=auth.uid() and public.community_active(auth.uid()));
create policy friends_read on public.community_friends for select to authenticated using((sender=auth.uid() or recipient=auth.uid()) and public.community_can_see(case when sender=auth.uid() then recipient else sender end));
create policy friends_add on public.community_friends for insert to authenticated with check(sender=auth.uid() and status='pending' and public.community_can_see(recipient));
create policy friends_remove on public.community_friends for delete to authenticated using(sender=auth.uid() or recipient=auth.uid());
create policy messages_read on public.community_messages for select to authenticated using((sender=auth.uid() or recipient=auth.uid()) and public.community_can_see(case when sender=auth.uid() then recipient else sender end));
create policy messages_send on public.community_messages for insert to authenticated with check(sender=auth.uid() and public.community_can_dm(recipient));
create policy reports_read on public.community_reports for select to authenticated using(reporter=auth.uid() or public.community_is_staff());
create policy reports_add on public.community_reports for insert to authenticated with check(reporter=auth.uid() and public.community_active(auth.uid()) and (post_id is null or exists(select 1 from public.community_posts p where p.id=post_id and p.author=target and public.community_post_visible(p.id))));
create policy moderation_read on public.community_moderation_log for select to authenticated using(public.community_is_staff());
-- Accept an invitation only as its recipient.
create function public.community_accept_friend(requester uuid) returns void language plpgsql security definer set search_path='' as $$
begin
 if not public.community_can_see(requester) then raise exception 'Unavailable'; end if;
 update public.community_friends set status='accepted' where sender=requester and recipient=auth.uid() and status='pending';
 if not found then raise exception 'Request not found'; end if;
end $$;
create function public.community_block_cleanup() returns trigger language plpgsql security definer set search_path='' as $$
begin
 delete from public.community_friends where (sender=new.blocker and recipient=new.blocked) or (sender=new.blocked and recipient=new.blocker);
 return new;
end $$;
create trigger community_block_cleanup after insert on public.community_blocks for each row execute function public.community_block_cleanup();
-- Sliding server-side limits; client-side limits alone can be bypassed.
create function public.community_rate_limit() returns trigger language plpgsql security definer set search_path='' as $$
declare uid uuid; n bigint;
begin
 uid:=auth.uid();
 if uid is null then raise exception 'Sign in required'; end if;
 perform pg_advisory_xact_lock(hashtextextended(uid::text||tg_table_name,0));
 if tg_table_name='community_posts' then
  select count(*) into n from public.community_posts where author=uid and created_at>now()-interval '1 hour';
  if n>=20 then raise exception 'Post limit reached'; end if;
 elsif tg_table_name='community_messages' then
  select count(*) into n from public.community_messages where sender=uid and created_at>now()-interval '1 hour';
  if n>=120 then raise exception 'Message limit reached'; end if;
 elsif tg_table_name='community_reactions' then
  select count(*) into n from public.community_reactions where user_id=uid and created_at>now()-interval '1 hour';
  if n>=120 then raise exception 'Reaction limit reached'; end if;
 elsif tg_table_name='community_reports' then
  select count(*) into n from public.community_reports where reporter=uid and created_at>now()-interval '1 day';
  if n>=10 then raise exception 'Report limit reached'; end if;
 elsif tg_table_name='community_friends' then
  select count(*) into n from public.community_friends where sender=uid and created_at>now()-interval '1 day';
  if n>=30 then raise exception 'Friend request limit reached'; end if;
 end if;
 return new;
end $$;
create trigger rate_posts before insert on public.community_posts for each row execute function public.community_rate_limit();
create trigger rate_messages before insert on public.community_messages for each row execute function public.community_rate_limit();
create trigger rate_reactions before insert on public.community_reactions for each row execute function public.community_rate_limit();
create trigger rate_reports before insert on public.community_reports for each row execute function public.community_rate_limit();
create trigger rate_friends before insert on public.community_friends for each row execute function public.community_rate_limit();
-- Rank recent posts with a time decay; older posts remain queryable and searchable.
create function public.community_feed(q text default '', mode text default 'hype', before_time timestamptz default null, before_id uuid default null, page_size int default 20)
returns table(post_id uuid,author uuid,body text,media_path text,media_kind text,created_at timestamptz,display_name text,roblox_username text,roblox_verified boolean,developer_badge boolean,avatar_url text,avatar_path text,likes bigint,reposts bigint,hypes bigint,my_reactions text[],score double precision)
language sql stable security invoker set search_path='' as $$
 with candidates as (
 select p.* from public.community_posts p where not p.removed
 and (coalesce(q,'')='' or to_tsvector('simple',p.body) @@ plainto_tsquery('simple',left(q,120)))
 and (mode<>'hype' or p.created_at>now()-interval '7 days')
 and (before_time is null or (p.created_at,p.id)<(before_time,coalesce(before_id,'ffffffff-ffff-ffff-ffff-ffffffffffff'::uuid)))
 order by p.created_at desc,p.id desc limit (case when mode='hype' then 200 else least(greatest(page_size,1),30) end)
 ), enriched as (
 select p.id,p.author,p.body,p.media_path,p.media_kind,p.created_at,a.display_name,a.roblox_username,a.roblox_verified,a.developer_badge,a.avatar_url,a.avatar_path,
 count(r.*) filter(where r.kind='like') likes,count(r.*) filter(where r.kind='repost') reposts,count(r.*) filter(where r.kind='hype') hypes,
 coalesce(array_agg(r.kind) filter(where r.user_id=auth.uid()),'{}'::text[]) my_reactions,
 ((1+count(r.*) filter(where r.kind='like')+2*count(r.*) filter(where r.kind='repost')+4*count(r.*) filter(where r.kind='hype'))/power(2+greatest(0,extract(epoch from(now()-p.created_at))/3600),0.7))::double precision score
 from candidates p join public.community_profiles a on a.id=p.author left join public.community_reactions r on r.post_id=p.id
 group by p.id,p.author,p.body,p.media_path,p.media_kind,p.created_at,a.display_name,a.roblox_username,a.roblox_verified,a.developer_badge,a.avatar_url,a.avatar_path
 )
 select * from enriched order by case when mode='hype' then enriched.score end desc nulls last,enriched.created_at desc,enriched.id desc limit least(greatest(page_size,1),30)
$$;
create function public.community_moderate(report uuid, decision text, ban_days int default 0, note text default '') returns void language plpgsql security definer set search_path='' as $$
declare r public.community_reports%rowtype;
begin
 if not public.community_is_staff() then raise exception 'Moderator required'; end if;
 if decision not in ('dismiss','remove_post','ban','unban') or length(note)>1000 or ban_days<0 or ban_days>3650 then raise exception 'Invalid decision'; end if;
 select * into r from public.community_reports where id=report for update;
 if not found then raise exception 'Report not found'; end if;
 if decision='remove_post' then update public.community_posts set removed=true where id=r.post_id;
 elsif decision='ban' then update public.community_profiles set banned_until=case when ban_days=0 then 'infinity'::timestamptz else now()+make_interval(days=>ban_days) end where id=r.target;
 elsif decision='unban' then update public.community_profiles set banned_until=null where id=r.target;
 end if;
 update public.community_reports set status=case when decision='dismiss' then 'dismissed' else 'reviewed' end where id=report;
 insert into public.community_moderation_log(moderator,target,action,reason) values(auth.uid(),r.target,decision,note);
end $$;
-- Storage stays private, including message images. Signed URLs must be short-lived.
insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values('community-media','community-media',false,524288,array['image/webp','image/jpeg','image/png','image/gif'])
on conflict(id) do nothing;
create policy community_media_upload on storage.objects for insert to authenticated with check(bucket_id='community-media' and public.community_active(auth.uid()) and (storage.foldername(name))[1]=auth.uid()::text and name ~ '^[0-9a-f-]{36}/[0-9a-f-]{36}\.(webp|jpg|png|gif)$');
create policy community_media_read on storage.objects for select to authenticated using(bucket_id='community-media' and public.community_active(auth.uid()) and (
 (storage.foldername(name))[1]=auth.uid()::text or
 exists(select 1 from public.community_profiles p where p.avatar_path=storage.objects.name and public.community_can_see(p.id)) or
 exists(select 1 from public.community_posts p where p.media_path=storage.objects.name and public.community_post_visible(p.id)) or
 exists(select 1 from public.community_messages m where m.media_path=storage.objects.name and (m.sender=auth.uid() or m.recipient=auth.uid()) and public.community_can_see(case when m.sender=auth.uid() then m.recipient else m.sender end))
));
-- Explicit cleanup only for unreferenced own uploads. Cache eviction never deletes server objects.
create policy community_media_delete on storage.objects for delete to authenticated using(bucket_id='community-media' and (storage.foldername(name))[1]=auth.uid()::text and not exists(select 1 from public.community_posts p where p.media_path=storage.objects.name) and not exists(select 1 from public.community_messages m where m.media_path=storage.objects.name) and not exists(select 1 from public.community_profiles p where p.avatar_path=storage.objects.name));
revoke execute on function public.community_active(uuid),public.community_is_staff(),public.community_can_see(uuid),public.community_post_visible(uuid),public.community_can_dm(uuid),public.community_accept_friend(uuid),public.community_feed(text,text,timestamptz,uuid,int),public.community_moderate(uuid,text,int,text),public.community_rate_limit(),public.community_block_cleanup() from public,anon;
grant execute on function public.community_active(uuid),public.community_is_staff(),public.community_can_see(uuid),public.community_post_visible(uuid),public.community_can_dm(uuid),public.community_accept_friend(uuid),public.community_feed(text,text,timestamptz,uuid,int),public.community_moderate(uuid,text,int,text) to authenticated;
commit;
