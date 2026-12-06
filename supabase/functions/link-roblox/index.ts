// Called only by the authenticated native app. Never trust a client-supplied username, badge, email or role.
import { createClient } from "npm:@supabase/supabase-js@2";
const json = (body: unknown, status=200) => Response.json(body,{status,headers:{"Cache-Control":"no-store"}});
Deno.serve(async req => {
  if(req.method!=="POST") return json({error:"Method not allowed"},405);
  const authorization=req.headers.get("Authorization");
  if(!authorization?.startsWith("Bearer ")) return json({error:"Sign in required"},401);
  const url=Deno.env.get("SUPABASE_URL")!, anon=Deno.env.get("SUPABASE_ANON_KEY")!, service=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const client=createClient(url,anon,{global:{headers:{Authorization:authorization}},auth:{persistSession:false}});
  const {data:{user},error}=await client.auth.getUser();
  const google=user?.identities?.find(i=>i.provider==="google");
  if(error||!user||!google||!user.email_confirmed_at||google.identity_data?.email_verified!==true) return json({error:"Verified Google account required"},403);
  let input;
  try {const raw=await req.text();if(raw.length>16000)return json({error:"Too large"},413);input=JSON.parse(raw);} catch {return json({error:"Invalid request"},400);}
  if(typeof input.roblox_access_token!=="string"||input.roblox_access_token.length>12000||input.roblox_access_token.length<10)return json({error:"Roblox authorization required"},400);
  const headers={Authorization:"Bearer "+input.roblox_access_token};
  const get=async (address:string,headers:Record<string,string>={})=>{
    const r=await fetch(address,{headers,redirect:"error",signal:AbortSignal.timeout(10000)});
    if(!r.ok) throw new Error("Identity provider unavailable");
    return await r.json();
  };
  try{
    const info=await get("https://apis.roblox.com/oauth/v1/userinfo",headers);
    const id=String(info.sub??"");
    if(!/^\d{1,20}$/.test(id))return json({error:"Roblox identity invalid"},403);
    const rb=await get("https://users.roblox.com/v1/users/"+id);
    if(String(rb.id)!==id||rb.isBanned)return json({error:"Roblox account unavailable"},403);
    const admin=createClient(url,service,{auth:{persistSession:false,autoRefreshToken:false}});
    const {data:old,error:readError}=await admin.from("community_profiles").select("*").eq("id",user.id).maybeSingle();
    if(readError)return json({error:"Database unavailable"},503);
    if(old?.banned_until&&(old.banned_until==="infinity"||new Date(old.banned_until)>new Date()))return json({error:"Account suspended"},403);
    if(old&&old.roblox_id!==id)return json({error:"Contact moderation to change the linked Roblox identity"},409);
    // Set these server-side only. Resolve the owner's Roblox username to its numeric ID once, not on every login.
    const ownerEmail=(Deno.env.get("DEVHUB_OWNER_EMAIL")??"").toLowerCase();
    const ownerId=Deno.env.get("DEVHUB_OWNER_ROBLOX_ID")??"";
    const verifiedEmail=String(google.identity_data?.email??"").toLowerCase();
    const developer=Boolean((ownerEmail&&verifiedEmail===ownerEmail)||(ownerId&&id===ownerId));
    let avatar="";
    try{const img=await get("https://thumbnails.roblox.com/v1/users/avatar-headshot?userIds="+id+"&size=150x150&format=Png&isCircular=false");const candidate=String(img.data?.[0]?.imageUrl??"");if(/^https:\/\/[a-zA-Z0-9.-]+\.rbxcdn\.com\//.test(candidate))avatar=candidate;}catch{}
    const fields={roblox_id:id,roblox_username:String(rb.name).slice(0,32),roblox_verified:rb.hasVerifiedBadge===true,developer_badge:developer,avatar_url:avatar};
    const result=old?await admin.from("community_profiles").update(fields).eq("id",user.id).select().single():await admin.from("community_profiles").insert({id:user.id,display_name:String(rb.displayName||rb.name).slice(0,60),...fields}).select().single();
    if(result.error)return json({error:result.error.code==="23505"?"Roblox account already linked":"Unable to create account"},409);
    return json({profile:result.data});
  }catch{return json({error:"Unable to verify Roblox identity"},502);}
});
