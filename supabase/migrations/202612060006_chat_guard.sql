begin;
create function devhub_private.community_group_keep_admin() returns trigger language plpgsql security definer set search_path='' as $$
begin
 perform 1 from public.community_groups where id=old.group_id for update;
 if not found then return old;end if;
 if not exists(select 1 from public.community_group_members where group_id=old.group_id and role='admin') then
 update public.community_group_members set role='admin' where group_id=old.group_id and user_id=(select user_id from public.community_group_members where group_id=old.group_id order by joined_at,user_id limit 1);
 end if;
 return old;
end $$;
revoke all on function devhub_private.community_group_keep_admin() from public,anon,authenticated;
create trigger community_group_keep_admin after delete on public.community_group_members for each row execute function devhub_private.community_group_keep_admin();
create function devhub_private.community_owned_media_unused(object_name text) returns boolean language sql stable security definer set search_path='' as $$
select devhub_private.community_active(auth.uid()) and object_name like auth.uid()::text||'/%'
 and not exists(select 1 from public.community_messages where media_path=object_name)
 and not exists(select 1 from public.community_posts where media_path=object_name)
 and not exists(select 1 from public.community_profiles where avatar_path=object_name or banner_path=object_name)
$$;
revoke all on function devhub_private.community_owned_media_unused(text) from public,anon,authenticated;
grant execute on function devhub_private.community_owned_media_unused(text) to authenticated;
alter policy community_media_delete on storage.objects using(bucket_id='community-media' and devhub_private.community_owned_media_unused(name));
commit;