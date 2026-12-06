begin;
create table public.community_groups(id uuid primary key default gen_random_uuid(),name text not null check(char_length(btrim(name)) between 1 and 60),created_by uuid references public.community_profiles(id) on delete set null,created_at timestamptz not null default now());
create table public.community_group_members(group_id uuid references public.community_groups(id) on delete cascade,user_id uuid references public.community_profiles(id) on delete cascade,role text not null default 'member' check(role in('admin','member')),joined_at timestamptz not null default now(),primary key(group_id,user_id));
create index community_group_member_user on public.community_group_members(user_id,group_id);
alter table public.community_groups enable row level security;
alter table public.community_group_members enable row level security;
revoke all on public.community_groups,public.community_group_members from public,anon,authenticated;
grant select on public.community_groups,public.community_group_members to authenticated;
create function devhub_private.community_in_group(gid uuid) returns boolean language sql stable security definer set search_path='' as $$
 select devhub_private.community_active(auth.uid()) and exists(select 1 from public.community_group_members m where m.group_id=gid and m.user_id=auth.uid())
$$;
revoke all on function devhub_private.community_in_group(uuid) from public,anon,authenticated;
grant execute on function devhub_private.community_in_group(uuid) to authenticated;
create policy groups_read on public.community_groups for select to authenticated using(devhub_private.community_in_group(id));
create policy group_members_read on public.community_group_members for select to authenticated using(devhub_private.community_in_group(group_id));
create function devhub_private.community_group_create(group_name text,member_ids uuid[]) returns uuid language plpgsql security definer set search_path='' as $$
declare me uuid:=auth.uid();gid uuid;person uuid;
begin
 if not devhub_private.community_active(me) then raise exception 'Sign in required' using errcode='42501';end if;
 if group_name is null or char_length(btrim(group_name)) not between 1 and 60 or coalesce(cardinality(member_ids),0) not between 1 and 9 then raise exception 'Choose 1 to 9 friends';end if;
 perform pg_advisory_xact_lock(hashtextextended(me::text||'groups',0));
 if (select count(*) from public.community_group_members where user_id=me)>=50 then raise exception 'Group limit reached';end if;
 foreach person in array member_ids loop
 if person is null or person=me or not devhub_private.community_can_dm(person) then raise exception 'Only accepted friends may join' using errcode='42501';end if;
 end loop;
 insert into public.community_groups(name,created_by) values(btrim(group_name),me) returning id into gid;
 insert into public.community_group_members(group_id,user_id,role) values(gid,me,'admin');
 insert into public.community_group_members(group_id,user_id) select gid,x from unnest(member_ids) x on conflict do nothing;
 return gid;
end $$;
create function devhub_private.community_group_manage(gid uuid,person uuid,operation text,new_name text default null) returns boolean language plpgsql security definer set search_path='' as $$
declare me uuid:=auth.uid();myrole text;targetrole text;
begin
 if not devhub_private.community_active(me) then raise exception 'Sign in required' using errcode='42501';end if;
 perform 1 from public.community_groups where id=gid for update;
 select role into myrole from public.community_group_members where group_id=gid and user_id=me;
 if myrole is null then raise exception 'Not a member' using errcode='42501';end if;
 select role into targetrole from public.community_group_members where group_id=gid and user_id=person;
 if operation='leave' then
 if myrole='admin' and (select count(*) from public.community_group_members where group_id=gid and role='admin')=1 and (select count(*) from public.community_group_members where group_id=gid)>1 then raise exception 'Promote another administrator before leaving';end if;
 delete from public.community_group_members where group_id=gid and user_id=me;
 if not exists(select 1 from public.community_group_members where group_id=gid) then delete from public.community_groups where id=gid;end if;
 return true;
 end if;
 if myrole<>'admin' then raise exception 'Administrator required' using errcode='42501';end if;
 if operation='rename' then update public.community_groups set name=btrim(new_name) where id=gid;return true;end if;
 if person is null or person=me then raise exception 'Invalid member';end if;
 if operation='add' then
 if not devhub_private.community_can_dm(person) then raise exception 'Only accepted friends may join' using errcode='42501';end if;
 if (select count(*) from public.community_group_members where group_id=gid)>=10 then raise exception 'Group is full';end if;
 insert into public.community_group_members(group_id,user_id) values(gid,person) on conflict do nothing;
 elsif operation='promote' and targetrole='member' then update public.community_group_members set role='admin' where group_id=gid and user_id=person;
 elsif operation='demote' and targetrole='admin' then update public.community_group_members set role='member' where group_id=gid and user_id=person;
 elsif operation='kick' and targetrole is not null then delete from public.community_group_members where group_id=gid and user_id=person;
 else raise exception 'Invalid group operation';end if;
 return true;
end $$;
create function public.community_group_create(group_name text,member_ids uuid[]) returns uuid language sql security invoker set search_path='' as $$select devhub_private.community_group_create(group_name,member_ids)$$;
create function public.community_group_manage(gid uuid,person uuid,operation text,new_name text default null) returns boolean language sql security invoker set search_path='' as $$select devhub_private.community_group_manage(gid,person,operation,new_name)$$;
alter table public.community_messages alter column recipient drop not null;
alter table public.community_messages add column group_id uuid references public.community_groups(id) on delete cascade,add column reply_to uuid references public.community_messages(id) on delete set null,add column edited_at timestamptz,add column forwarded_from uuid references public.community_messages(id) on delete set null,add column attachment_name text check(char_length(attachment_name)<=160);
alter table public.community_messages add constraint message_destination check((recipient is null)<>(group_id is null));
alter table public.community_messages drop constraint community_messages_media_kind_check;
alter table public.community_messages add constraint message_media_kind check(media_kind in('image','gif','file','audio'));
alter table public.community_messages drop constraint community_messages_check;
create index community_messages_group_time on public.community_messages(group_id,created_at desc,id);
create function devhub_private.community_message_visible(mid uuid) returns boolean language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.community_messages m where m.id=mid and
 ((m.group_id is not null and devhub_private.community_in_group(m.group_id) and devhub_private.community_can_see(m.sender)) or
 (m.group_id is null and (m.sender=auth.uid() or m.recipient=auth.uid()) and devhub_private.community_can_see(case when m.sender=auth.uid() then m.recipient else m.sender end))))
$$;
revoke all on function devhub_private.community_message_visible(uuid) from public,anon,authenticated;
grant execute on function devhub_private.community_message_visible(uuid) to authenticated;
drop policy messages_read on public.community_messages;
drop policy messages_send on public.community_messages;
create policy messages_read on public.community_messages for select to authenticated using(devhub_private.community_message_visible(id));
create policy messages_send on public.community_messages for insert to authenticated with check(sender=auth.uid() and ((group_id is not null and devhub_private.community_in_group(group_id)) or (group_id is null and devhub_private.community_can_dm(recipient))));
create policy messages_edit on public.community_messages for update to authenticated using(sender=auth.uid() and devhub_private.community_message_visible(id)) with check(sender=auth.uid() and devhub_private.community_message_visible(id));
create policy messages_remove on public.community_messages for delete to authenticated using(sender=auth.uid() and devhub_private.community_message_visible(id));
grant insert(group_id,reply_to,forwarded_from,attachment_name),update(body),delete on public.community_messages to authenticated;
create function devhub_private.community_message_guard() returns trigger language plpgsql security definer set search_path='' as $$
declare src public.community_messages%rowtype;
begin
 if tg_op='UPDATE' then
 if new.body is distinct from old.body then new.edited_at=now();end if;return new;
 end if;
 if new.reply_to is not null then
 select * into src from public.community_messages where id=new.reply_to;
 if not found or not devhub_private.community_message_visible(src.id) or not ((new.group_id is not null and new.group_id=src.group_id) or (new.group_id is null and src.group_id is null and ((new.sender=src.sender and new.recipient=src.recipient) or (new.sender=src.recipient and new.recipient=src.sender)))) then raise exception 'Invalid reply';end if;
 end if;
 if new.forwarded_from is not null then
 select * into src from public.community_messages where id=new.forwarded_from;
 if not found or not devhub_private.community_message_visible(src.id) then raise exception 'Invalid forward' using errcode='42501';end if;
 new.body=src.body;new.media_path=src.media_path;new.media_kind=src.media_kind;new.attachment_name=src.attachment_name;
 elsif new.media_path is not null and new.media_path not like new.sender::text||'/%' then raise exception 'Invalid media owner';end if;
 if new.media_path is not null and new.media_path !~ '^[a-f0-9-]{36}/[a-f0-9-]{36}[.](webp|jpg|png|gif|bin|m4a)$' then raise exception 'Invalid media path';end if;
 return new;
end $$;
revoke all on function devhub_private.community_message_guard() from public,anon,authenticated;
create trigger community_message_guard before insert or update of body on public.community_messages for each row execute function devhub_private.community_message_guard();
create table public.community_message_reactions(message_id uuid references public.community_messages(id) on delete cascade,user_id uuid references public.community_profiles(id) on delete cascade,emoji text not null check(emoji in('❤️','👍','😂','😮','😢','🔥','👏','😍')),primary key(message_id,user_id));
alter table public.community_message_reactions enable row level security;
revoke all on public.community_message_reactions from public,anon,authenticated;
grant select,insert,delete on public.community_message_reactions to authenticated;
create policy message_reactions_read on public.community_message_reactions for select to authenticated using(devhub_private.community_message_visible(message_id));
create policy message_reactions_add on public.community_message_reactions for insert to authenticated with check(user_id=auth.uid() and devhub_private.community_message_visible(message_id));
create policy message_reactions_remove on public.community_message_reactions for delete to authenticated using(user_id=auth.uid() and devhub_private.community_message_visible(message_id));
create table devhub_private.chat_presence(user_id uuid primary key references public.community_profiles(id) on delete cascade,last_seen timestamptz not null default now(),typing_peer uuid,typing_group uuid,typing_until timestamptz);
revoke all on devhub_private.chat_presence from public,anon,authenticated;
create function devhub_private.community_presence(peer uuid default null,gid uuid default null,typing boolean default false) returns boolean language plpgsql security definer set search_path='' as $$
begin
 if not devhub_private.community_active(auth.uid()) then raise exception 'Sign in required' using errcode='42501';end if;
 if typing and not ((peer is not null and devhub_private.community_can_dm(peer)) or (gid is not null and devhub_private.community_in_group(gid))) then raise exception 'Invalid conversation';end if;
 insert into devhub_private.chat_presence(user_id,last_seen,typing_peer,typing_group,typing_until) values(auth.uid(),now(),case when typing then peer end,case when typing then gid end,case when typing then now()+interval '6 seconds' end)
 on conflict(user_id) do update set last_seen=excluded.last_seen,typing_peer=excluded.typing_peer,typing_group=excluded.typing_group,typing_until=excluded.typing_until;
 return true;
end $$;
create function devhub_private.community_chat_presence(peer uuid default null,gid uuid default null) returns jsonb language sql stable security definer set search_path='' as $$
 select jsonb_build_object('online',coalesce(bool_or(last_seen>now()-interval '65 seconds'),false),'typing',coalesce(bool_or(typing_until>now() and ((gid is not null and typing_group=gid) or (gid is null and typing_peer=auth.uid()))),false)) from devhub_private.chat_presence p where p.user_id<>auth.uid() and ((gid is null and p.user_id=peer and devhub_private.community_can_dm(peer)) or (gid is not null and devhub_private.community_in_group(gid) and exists(select 1 from public.community_group_members m where m.group_id=gid and m.user_id=p.user_id) and devhub_private.community_can_see(p.user_id)))
$$;
create function public.community_presence(peer uuid default null,gid uuid default null,typing boolean default false) returns boolean language sql security invoker set search_path='' as $$select devhub_private.community_presence(peer,gid,typing)$$;
create function public.community_chat_presence(peer uuid default null,gid uuid default null) returns jsonb language sql stable security invoker set search_path='' as $$select devhub_private.community_chat_presence(peer,gid)$$;
revoke all on function devhub_private.community_group_create(text,uuid[]),devhub_private.community_group_manage(uuid,uuid,text,text),public.community_group_create(text,uuid[]),public.community_group_manage(uuid,uuid,text,text),devhub_private.community_presence(uuid,uuid,boolean),devhub_private.community_chat_presence(uuid,uuid),public.community_presence(uuid,uuid,boolean),public.community_chat_presence(uuid,uuid) from public,anon,authenticated;
grant execute on function devhub_private.community_group_create(text,uuid[]),devhub_private.community_group_manage(uuid,uuid,text,text),public.community_group_create(text,uuid[]),public.community_group_manage(uuid,uuid,text,text),devhub_private.community_presence(uuid,uuid,boolean),devhub_private.community_chat_presence(uuid,uuid),public.community_presence(uuid,uuid,boolean),public.community_chat_presence(uuid,uuid) to authenticated;
create policy community_chat_media_read on storage.objects for select to authenticated using(bucket_id='community-media' and exists(select 1 from public.community_messages m where m.media_path=storage.objects.name and devhub_private.community_message_visible(m.id)));
alter policy community_media_upload on storage.objects with check(bucket_id='community-media' and devhub_private.community_active(auth.uid()) and (storage.foldername(name))[1]=auth.uid()::text and name ~ '^[a-f0-9-]{36}/[a-f0-9-]{36}[.](webp|jpg|png|gif|bin|m4a)$');
update storage.buckets set file_size_limit=2097152,allowed_mime_types=array['image/webp','image/jpeg','image/png','image/gif','application/octet-stream','audio/mp4'] where id='community-media';
commit;