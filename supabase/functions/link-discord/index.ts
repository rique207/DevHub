const json=(obj:unknown,status=200)=>Response.json(obj,{status,headers:{"Cache-Control":"no-store"}});
const page=(ok:boolean)=>new Response("<!doctype html><html lang='en'><meta name='viewport' content='width=device-width, initial-scale=1'><title>DevHub · Discord</title><body style='margin:0;background:#11151b;color:#fff;font:16px system-ui;display:grid;place-items:center;min-height:100vh'><main style='max-width:330px;padding:24px;text-align:center'><h1>DevHub</h1><h2>"+(ok?"Discord connected":"Connection unavailable")+"</h2><p>"+(ok?"Return to DevHub to see your linked account.":"Return to DevHub and try connecting again. If this account is already linked elsewhere, unlink it there first.")+"</p></main></body></html>",{status:ok?200:400,headers:{"Content-Type":"text/html; charset=utf-8","Cache-Control":"no-store","Referrer-Policy":"no-referrer","Content-Security-Policy":"default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'"}});
Deno.serve(async req=>{
 const base=Deno.env.get("SUPABASE_URL")||"",key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")||"",pub=Deno.env.get("SUPABASE_ANON_KEY")||"",client=Deno.env.get("DISCORD_CLIENT_ID")||"",secret=Deno.env.get("DISCORD_CLIENT_SECRET")||"";
 if(!base||!key||!pub||!client||!secret)return req.method==="POST"?json({error:"Discord OAuth is not configured yet"},503):page(false);
 const redirect=base+"/functions/v1/link-discord";
 try{
 if(req.method==="POST"){
  const auth=req.headers.get("Authorization")||"";
  if(!auth.startsWith("Bearer "))return json({error:"Sign in required"},401);
  const started=await fetch(base+"/rest/v1/rpc/community_discord_start",{method:"POST",headers:{apikey:pub,Authorization:auth,"Content-Type":"application/json"},body:"{}"});
  if(!started.ok)return json({error:"Sign in required"},403);
  const state=await started.json();
  if(typeof state!=="string"||!/^[a-f0-9-]{36}$/.test(state))return json({error:"Could not start Discord linking"},500);
  const u=new URL("https://discord.com/oauth2/authorize");u.search=new URLSearchParams({client_id:client,response_type:"code",redirect_uri:redirect,scope:"identify",state,prompt:"consent"}).toString();return json({url:u.href});
 }
 if(req.method!=="GET")return json({error:"Method not allowed"},405);
 const u=new URL(req.url),state=u.searchParams.get("state")||"",code=u.searchParams.get("code")||"";
 if(!/^[a-f0-9-]{36}$/.test(state)||!code||code.length>1024)return page(false);
 const exchange=await fetch("https://discord.com/api/v10/oauth2/token",{method:"POST",headers:{"Content-Type":"application/x-www-form-urlencoded"},body:new URLSearchParams({grant_type:"authorization_code",code,redirect_uri:redirect,client_id:client,client_secret:secret})});
 if(!exchange.ok)return page(false);
 const token=await exchange.json();if(typeof token.access_token!=="string")return page(false);
 const profile=await fetch("https://discord.com/api/v10/users/@me",{headers:{Authorization:"Bearer "+token.access_token}});
 if(!profile.ok)return page(false);const me=await profile.json();
 if(typeof me.id!=="string"||!/^[0-9]{16,22}$/.test(me.id)||typeof me.username!=="string")return page(false);
 const saved=await fetch(base+"/rest/v1/rpc/community_discord_redeem",{method:"POST",headers:{apikey:key,Authorization:"Bearer "+key,"Content-Type":"application/json"},body:JSON.stringify({s:state,discord_user_id:me.id,discord_name:me.username})});
 return page(saved.ok&&await saved.json()===true);
 }catch{return req.method==="POST"?json({error:"Discord connection failed"},500):page(false)}
});