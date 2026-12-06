begin;
create or replace function devhub_private.community_post_visible(pid uuid) returns boolean language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.community_posts p where p.id=pid and not p.removed and p.portfolio_url is not null and devhub_private.community_can_see(p.author))
$$;
alter table public.community_posts add constraint portfolio_title_required check(portfolio_url is null or portfolio_title is not null);
alter function public.community_discord_start() set schema devhub_private;
alter function public.community_discord_unlink() set schema devhub_private;
alter function public.community_discord_redeem(uuid,text,text) set schema devhub_private;
grant usage on schema devhub_private to service_role;
create function public.community_discord_start() returns uuid language sql security invoker set search_path='' as $$select devhub_private.community_discord_start()$$;
create function public.community_discord_unlink() returns boolean language sql security invoker set search_path='' as $$select devhub_private.community_discord_unlink()$$;
create function public.community_discord_redeem(s uuid,discord_user_id text,discord_name text) returns boolean language sql security invoker set search_path='' as $$select devhub_private.community_discord_redeem(s,discord_user_id,discord_name)$$;
revoke all on function public.community_discord_start(),public.community_discord_unlink(),public.community_discord_redeem(uuid,text,text) from public,anon,authenticated;
grant execute on function public.community_discord_start(),public.community_discord_unlink() to authenticated;
grant execute on function public.community_discord_redeem(uuid,text,text) to service_role;
create or replace function public.community_activity(since timestamptz default now()-interval '30 minutes') returns jsonb language sql stable security invoker set search_path='' as $$
 select jsonb_build_object('measured_at',now(),'posts',(select count(*) from public.community_posts p join public.community_follows f on f.followed=p.author where f.follower=auth.uid() and not p.removed and p.portfolio_url is not null and p.created_at>greatest(since,f.created_at,now()-interval '7 days')),'reviews',(select count(*) from public.community_reviews where target=auth.uid() and created_at>greatest(since,now()-interval '7 days')),'jobs',(select count(*) from public.community_jobs where not closed and author<>auth.uid() and created_at>greatest(since,now()-interval '7 days')))
$$;
commit;