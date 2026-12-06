begin;
create or replace function devhub_private.community_job_limit() returns trigger language plpgsql security definer set search_path='' as $$
begin
 if new.closed or (tg_op='UPDATE' and not old.closed) then return new;end if;
 perform pg_advisory_xact_lock(hashtextextended(new.author::text||'jobs',0));
 if (select count(*) from public.community_jobs where author=new.author and not closed)>=10 then raise exception 'Maximum 10 active recruitments';end if;
 return new;
end $$;
drop trigger community_job_limit on public.community_jobs;
create trigger community_job_limit before insert or update of closed on public.community_jobs for each row execute function devhub_private.community_job_limit();
create or replace function devhub_private.community_admin_metrics() returns jsonb language plpgsql stable security definer set search_path='' as $$
begin
 if auth.uid() is null or not public.community_is_staff() then raise exception 'Administrator required' using errcode='42501';end if;
 return jsonb_build_object('measured_at',now(),'database_bytes',pg_database_size(current_database()),'media_bytes',(select coalesce(sum(case when metadata->>'size' ~ '^[0-9]{1,15}$' then (metadata->>'size')::bigint else 0 end),0) from storage.objects where bucket_id='community-media'),'media_files',(select count(*) from storage.objects where bucket_id='community-media'),'users',(select count(*) from public.community_profiles),'posts',(select count(*) from public.community_posts where not removed and portfolio_url is not null),'jobs',(select count(*) from public.community_jobs where not closed),'comments',(select count(*) from public.community_comments c join public.community_posts p on p.id=c.post_id where not p.removed and p.portfolio_url is not null),'reviews',(select count(*) from public.community_reviews),'reactions',(select count(*) from public.community_reactions r join public.community_posts p on p.id=r.post_id where not p.removed and p.portfolio_url is not null and r.kind in('hype','repost')),'followers',(select count(*) from public.community_follows),'views',(select coalesce(sum(views),0) from public.community_posts where not removed and portfolio_url is not null),'pending_reports',(select count(*) from public.community_reports where status='pending'),'posts_24h',(select count(*) from public.community_posts where not removed and portfolio_url is not null and created_at>now()-interval '24 hours'),'comments_24h',(select count(*) from public.community_comments c join public.community_posts p on p.id=c.post_id where not p.removed and p.portfolio_url is not null and c.created_at>now()-interval '24 hours'));
end $$;
commit;