-- Public profile appearance: only owner editable; badges remain server-controlled.
begin;
alter table public.community_profiles add column if not exists profile_accent text not null default '#5865f2' check (profile_accent ~ '^#[0-9a-fA-F]{6}$');
alter table public.community_profiles add column if not exists banner_path text check(banner_path is null or banner_path ~ ('^'||id::text||'/[a-f0-9-]{36}\.(webp|jpg|png|gif)$'));
grant update(profile_accent,banner_path) on public.community_profiles to authenticated;
create policy community_banner_read on storage.objects for select to authenticated using(bucket_id='community-media' and devhub_private.community_active(auth.uid()) and exists(select 1 from public.community_profiles p where p.banner_path=storage.objects.name and devhub_private.community_can_see(p.id)));
alter policy community_media_delete on storage.objects using(bucket_id='community-media' and (storage.foldername(name))[1]=auth.uid()::text and not exists(select 1 from public.community_posts p where p.media_path=storage.objects.name) and not exists(select 1 from public.community_messages m where m.media_path=storage.objects.name) and not exists(select 1 from public.community_profiles p where p.avatar_path=storage.objects.name or p.banner_path=storage.objects.name));
commit;