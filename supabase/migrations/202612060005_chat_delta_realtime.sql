begin;
alter policy messages_read on public.community_messages using ((group_id is not null and devhub_private.community_in_group(group_id) and devhub_private.community_can_see(sender)) or (group_id is null and (sender=auth.uid() or recipient=auth.uid()) and devhub_private.community_can_see(case when sender=auth.uid() then recipient else sender end)));
alter policy messages_edit on public.community_messages using (sender=auth.uid() and ((group_id is not null and devhub_private.community_in_group(group_id)) or (group_id is null and devhub_private.community_can_see(recipient)))) with check (sender=auth.uid() and ((group_id is not null and devhub_private.community_in_group(group_id)) or (group_id is null and devhub_private.community_can_see(recipient))));
alter table devhub_private.chat_presence enable row level security;
create function public.community_chat_delta(peer uuid default null,gid uuid default null,known_signature text default '') returns jsonb language plpgsql stable security invoker set search_path='' as $$
declare rows jsonb;sig text;allowed boolean;
begin
 allowed:=case when gid is not null then devhub_private.community_in_group(gid) else devhub_private.community_can_dm(peer) end;
 if not coalesce(allowed,false) then return jsonb_build_object('allowed',false);end if;
 select coalesce(jsonb_agg(to_jsonb(x) order by x.created_at,x.id),'[]'::jsonb) into rows from (
 select m.*,coalesce((select jsonb_agg(jsonb_build_object('user_id',r.user_id,'emoji',r.emoji) order by r.user_id) from public.community_message_reactions r where r.message_id=m.id),'[]'::jsonb) reactions,
 (select jsonb_build_object('id',p.id,'display_name',p.display_name,'roblox_username',p.roblox_username,'avatar_url',p.avatar_url,'avatar_path',p.avatar_path,'roblox_verified',p.roblox_verified,'developer_badge',p.developer_badge) from public.community_profiles p where p.id=m.sender) person
 from public.community_messages m where (gid is not null and m.group_id=gid) or (gid is null and m.group_id is null and ((m.sender=auth.uid() and m.recipient=peer) or (m.sender=peer and m.recipient=auth.uid()))) order by m.created_at desc,m.id desc limit 30
 ) x;
 sig:=md5(rows::text);
 return jsonb_build_object('allowed',true,'signature',sig,'rows',case when sig=known_signature then null else rows end,'presence',devhub_private.community_chat_presence(peer,gid));
end $$;
revoke all on function public.community_chat_delta(uuid,uuid,text) from public,anon,authenticated;
grant execute on function public.community_chat_delta(uuid,uuid,text) to authenticated;
alter publication supabase_realtime add table public.community_messages;
commit;