-- Production cleanup was performed via the Storage API before this migration.
-- For another installation, remove the queued objects via Storage API first.
do $$
begin
 if exists(select 1 from storage.objects o join devhub_private.dm_cleanup q on q.name=o.name where o.bucket_id='community-media') then
 raise exception 'Delete queued retired-chat attachments through the Storage API first';
 end if;
end $$;
drop function if exists public.community_dm_cleanup_list(uuid);
drop table if exists devhub_private.dm_cleanup_auth;
drop table if exists devhub_private.dm_cleanup;