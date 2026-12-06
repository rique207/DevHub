begin;
alter table public.community_posts add column if not exists edited_at timestamptz;
create function devhub_private.community_stamp_edit() returns trigger language plpgsql set search_path='' as $$
begin if new.body is distinct from old.body then new.edited_at=now();end if;return new;end $$;
create trigger community_stamp_edit before update of body on public.community_posts for each row execute function devhub_private.community_stamp_edit();
revoke all on function devhub_private.community_stamp_edit() from public,anon,authenticated;
create table public.community_comments (
 id uuid primary key default gen_random_uuid(),
 post_id uuid not null references public.community_posts(id) on delete cascade,
 author uuid not null references public.community_profiles(id) on delete cascade,
 body text not null check(length(btrim(body)) between 1 and 1000 and char_length(body)<=1000),
 created_at timestamptz not null default now()
);
create index community_comments_post on public.community_comments(post_id,created_at desc,id);
create index community_comments_author on public.community_comments(author,created_at desc);
create table public.community_reviews (
 reviewer uuid not null references public.community_profiles(id) on delete cascade,
 target uuid not null references public.community_profiles(id) on delete cascade,
 stars smallint not null check(stars between 1 and 5),
 body text not null check(length(btrim(body)) between 1 and 1000 and char_length(body)<=1000),
 created_at timestamptz not null default now(),
 updated_at timestamptz not null default now(),
 primary key(reviewer,target),check(reviewer<>target)
);
create index community_reviews_target on public.community_reviews(target,updated_at desc);
alter table public.community_comments enable row level security;
alter table public.community_reviews enable row level security;
revoke all on public.community_comments,public.community_reviews from anon,authenticated;
grant select on public.community_comments,public.community_reviews to authenticated;
grant insert(post_id,author,body),delete on public.community_comments to authenticated;
grant insert(reviewer,target,stars,body),update(stars,body),delete on public.community_reviews to authenticated;
create policy comments_read on public.community_comments for select to authenticated using (devhub_private.community_post_visible(post_id) and devhub_private.community_can_see(author));
create policy comments_create on public.community_comments for insert to authenticated with check(author=auth.uid() and devhub_private.community_post_visible(post_id));
create policy comments_delete on public.community_comments for delete to authenticated using((author=auth.uid() and devhub_private.community_active(auth.uid())) or public.community_is_staff());
create policy reviews_read on public.community_reviews for select to authenticated using(devhub_private.community_can_see(reviewer) and devhub_private.community_can_see(target));
create policy reviews_create on public.community_reviews for insert to authenticated with check(reviewer=auth.uid() and reviewer<>target and devhub_private.community_can_see(target));
create policy reviews_update on public.community_reviews for update to authenticated using(reviewer=auth.uid() and devhub_private.community_can_see(target)) with check(reviewer=auth.uid() and reviewer<>target and devhub_private.community_can_see(target));
create policy reviews_delete on public.community_reviews for delete to authenticated using((reviewer=auth.uid() and devhub_private.community_active(auth.uid())) or public.community_is_staff());
create function devhub_private.community_feedback_limit() returns trigger language plpgsql security definer set search_path='' as $$
declare uid uuid:=auth.uid();n bigint;
begin
 if uid is null then raise exception 'Sign in required';end if;
 perform pg_advisory_xact_lock(hashtextextended(uid::text||tg_table_name,0));
 if tg_table_name='community_comments' then
 select count(*) into n from public.community_comments where author=uid and created_at>now()-interval '1 hour';
 if n>=60 then raise exception 'Comment limit reached';end if;
 elsif tg_op='INSERT' then
 select count(*) into n from public.community_reviews where reviewer=uid and created_at>now()-interval '1 day';
 if n>=15 then raise exception 'Review limit reached';end if;
 else
 if old.updated_at>now()-interval '30 seconds' then raise exception 'Wait before updating a review';end if;
 new.updated_at=now();
 end if;
 return new;
end $$;
revoke all on function devhub_private.community_feedback_limit() from public,anon,authenticated;
create trigger community_comment_limit before insert on public.community_comments for each row execute function devhub_private.community_feedback_limit();
create trigger community_review_limit before insert or update on public.community_reviews for each row execute function devhub_private.community_feedback_limit();
-- Both profile and feed use the same permission-filtered post projection.
create function public.community_post_cards(profile_id uuid default null,post_ids uuid[] default null) returns jsonb
language sql stable security invoker set search_path='' as $$
 select coalesce(jsonb_agg(to_jsonb(x) order by x.created_at desc,x.post_id desc),'[]'::jsonb) from (
 select p.id as post_id,p.author,p.body,p.media_path,p.media_kind,p.created_at,p.edited_at,
 a.display_name,a.roblox_username,a.roblox_verified,a.developer_badge,a.avatar_url,a.avatar_path,
 (select count(*) from public.community_reactions r where r.post_id=p.id and r.kind='like') likes,
 (select count(*) from public.community_reactions r where r.post_id=p.id and r.kind='repost') reposts,
 (select count(*) from public.community_reactions r where r.post_id=p.id and r.kind='hype') hypes,
 (select coalesce(array_agg(r.kind),'{}'::text[]) from public.community_reactions r where r.post_id=p.id and r.user_id=auth.uid()) my_reactions,
 (select count(*) from public.community_comments c where c.post_id=p.id) comments
 from (select * from public.community_posts where not removed and ((profile_id is not null and author=profile_id) or (post_ids is not null and id=any(post_ids[1:30]))) order by created_at desc,id desc limit 30) p
 join public.community_profiles a on a.id=p.author
 ) x
$$;
create function public.community_review_summary(profile_id uuid) returns jsonb language sql stable security invoker set search_path='' as $$
 select jsonb_build_object('average',coalesce(round(avg(stars),2),0),'count',count(*)) from public.community_reviews where target=profile_id
$$;
-- Aggregate diagnostics only. No user identifiers, private messages, tokens or secrets.
create function devhub_private.community_admin_metrics() returns jsonb language plpgsql stable security definer set search_path='' as $$
begin
 if auth.uid() is null or not public.community_is_staff() then raise exception 'Administrator required' using errcode='42501';end if;
 return jsonb_build_object(
 'measured_at',now(),'database_bytes',pg_database_size(current_database()),
 'media_bytes',(select coalesce(sum(case when metadata->>'size' ~ '^[0-9]{1,15}$' then (metadata->>'size')::bigint else 0 end),0) from storage.objects where bucket_id='community-media'),
 'media_files',(select count(*) from storage.objects where bucket_id='community-media'),
 'users',(select count(*) from public.community_profiles),
 'posts',(select count(*) from public.community_posts where not removed),
 'comments',(select count(*) from public.community_comments),
 'reviews',(select count(*) from public.community_reviews),
 'reactions',(select count(*) from public.community_reactions),
 'messages',(select count(*) from public.community_messages),
 'pending_reports',(select count(*) from public.community_reports where status='pending'),
 'posts_24h',(select count(*) from public.community_posts where not removed and created_at>now()-interval '24 hours'),
 'comments_24h',(select count(*) from public.community_comments where created_at>now()-interval '24 hours')
 );
end $$;
create function public.community_admin_metrics() returns jsonb language sql stable security invoker set search_path='' as $$ select devhub_private.community_admin_metrics() $$;
revoke all on function public.community_post_cards(uuid,uuid[]),public.community_review_summary(uuid),public.community_admin_metrics(),devhub_private.community_admin_metrics() from public,anon,authenticated;
grant execute on function public.community_post_cards(uuid,uuid[]),public.community_review_summary(uuid),public.community_admin_metrics(),devhub_private.community_admin_metrics() to authenticated;
commit;