package com.devhub.mobile;
import android.content.*;
import android.net.Uri;
import android.util.Base64;
import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.concurrent.*;
/** Roblox public OAuth client, authorization code + PKCE, in the system browser. */
final class RobloxAuth {
 static final String REDIRECT="com.devhub.mobile://oauth/roblox";
 final MainActivity a; final SharedPreferences p; final ExecutorService io=Executors.newSingleThreadExecutor();
 RobloxAuth(MainActivity activity){a=activity;p=a.getSharedPreferences("roblox_oauth",0);}
 String client(){return BuildConfig.ROBLOX_CLIENT_ID.isEmpty()?p.getString("client",""):BuildConfig.ROBLOX_CLIENT_ID;}
 String takeResult(){String user=a.cloud.verifiedAccount();if(user.isEmpty()||!user.equals(p.getString("resultUser","")))return "";String s=p.getString("result","");p.edit().remove("result").remove("resultUser").apply();return s;}
 static String random(){byte[] b=new byte[32];new SecureRandom().nextBytes(b);return Base64.encodeToString(b,Base64.URL_SAFE|Base64.NO_PADDING|Base64.NO_WRAP);}
 void login(String id){
  String user=a.cloud.verifiedAccount();if(user.isEmpty())return;
  if(id==null||!id.matches("[0-9]{6,40}")){a.send("rbError","Roblox sign-in is not configured by the developer yet.");return;}
  try{
   String v=random(),state=random(),challenge=Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(v.getBytes(StandardCharsets.US_ASCII)),Base64.URL_SAFE|Base64.NO_PADDING|Base64.NO_WRAP);
   p.edit().putString("client",id).putString("state",state).putString("verifier",v).putString("user",user).putLong("expires",System.currentTimeMillis()+600000).remove("result").remove("resultUser").commit();
   Uri url=Uri.parse("https://apis.roblox.com/oauth/v1/authorize").buildUpon().appendQueryParameter("client_id",id).appendQueryParameter("redirect_uri",REDIRECT).appendQueryParameter("scope","openid profile").appendQueryParameter("response_type","code").appendQueryParameter("state",state).appendQueryParameter("code_challenge",challenge).appendQueryParameter("code_challenge_method","S256").build();
   a.startActivity(new Intent(Intent.ACTION_VIEW,url));
  }catch(Exception e){a.send("rbError","Could not open Roblox authorization.");}
 }
 void handle(Intent intent){
  if(intent==null||intent.getData()==null)return;Uri u=intent.getData();
  if(!"com.devhub.mobile".equals(u.getScheme())||!"oauth".equals(u.getHost())||!"/roblox".equals(u.getPath()))return;
  String state=p.getString("state",""),v=p.getString("verifier",""),user=p.getString("user",""),id=client(),code=u.getQueryParameter("code");
  if(state.isEmpty()||!state.equals(u.getQueryParameter("state"))||System.currentTimeMillis()>p.getLong("expires",0)||!user.equals(a.cloud.verifiedAccount()))return;
  p.edit().remove("state").remove("verifier").remove("user").remove("expires").commit();
  if(code==null||code.isEmpty()){a.send("rbError","Roblox sign-in cancelled.");return;}
  io.execute(()->{try{
   String form="grant_type=authorization_code&client_id="+enc(id)+"&code="+enc(code)+"&redirect_uri="+enc(REDIRECT)+"&code_verifier="+enc(v);
   JSONObject token=request("https://apis.roblox.com/oauth/v1/token",form,null);
   JSONObject info=request("https://apis.roblox.com/oauth/v1/userinfo",null,token.getString("access_token"));
   String uid=info.getString("sub");if(!uid.matches("[0-9]{1,20}"))throw new IOException("Invalid Roblox ID");
   JSONObject profile=new JSONObject().put("id",uid).put("username",info.optString("preferred_username",uid)).put("name",info.optString("name",uid)).put("picture",info.optString("picture",""));
   if(!user.equals(a.cloud.verifiedAccount()))return;
   p.edit().putString("resultUser",user).putString("result",profile.toString()).commit();
   a.send("rbLinked",profile.toString());if(a.community.configured())a.community.linkRoblox(token.getString("access_token"),user);
  }catch(Exception e){a.send("rbError","Roblox OAuth failed: "+e.getMessage());}});
 }
 static String enc(String s)throws Exception{return URLEncoder.encode(s,"UTF-8");}
 static JSONObject request(String url,String form,String token)throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(15000);c.setRequestProperty("Accept","application/json");
  try{
   if(token!=null)c.setRequestProperty("Authorization","Bearer "+token);
   if(form!=null){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");try(OutputStream out=c.getOutputStream()){out.write(form.getBytes(StandardCharsets.UTF_8));}}
   int status=c.getResponseCode();if(status!=200)throw new IOException("HTTP "+status);
   try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>1000000)throw new IOException("Response too large");out.write(b,0,n);}return new JSONObject(out.toString("UTF-8"));}
  }finally{c.disconnect();}
 }
 void close(){io.shutdownNow();}
}
