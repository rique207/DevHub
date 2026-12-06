package com.devhub.mobile;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.os.CancellationSignal;
import android.util.Base64;
import androidx.credentials.*;
import androidx.credentials.exceptions.GetCredentialException;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import org.json.*;
import java.net.*;
import java.io.*;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.*;

/** The WebView never receives provider tokens, access tokens, refresh tokens or private API keys. */
final class CommunityClient {
 private static final String ALIAS="devhub-community-v1", BUCKET="community-media";
 private static final String URL=BuildConfig.SUPABASE_URL, KEY=BuildConfig.SUPABASE_PUBLISHABLE_KEY;
 private final MainActivity a;private final ChatRealtime realtime;private final SharedPreferences store;private final ExecutorService io=Executors.newSingleThreadExecutor();
 private volatile boolean closed=false, signingIn=false;
 private final java.util.concurrent.atomic.AtomicLong realtimeGeneration=new java.util.concurrent.atomic.AtomicLong();
 private String access="",refresh="",uid="",email="";private long expires=0;
 CommunityClient(MainActivity a){this.a=a;realtime=new ChatRealtime(a);store=a.getSharedPreferences("community_session",0);}
 boolean configured(){return !URL.isEmpty()&&!KEY.isEmpty()&&!BuildConfig.GOOGLE_WEB_CLIENT_ID.isEmpty()&&!BuildConfig.ROBLOX_CLIENT_ID.isEmpty();}
 private void emit(String event,String data){if(!closed)a.send(event,data);}
 private void statusMessage(String state,JSONObject profile,String error){try{JSONObject x=new JSONObject().put("state",state).put("error",error);if(profile!=null)x.put("profile",profile);emit("communityState",x.toString());}catch(Exception ignored){}}
 void login(){
  if(!configured()||a.cloud.verifiedAccount().isEmpty()||signingIn)return;
  signingIn=true;statusMessage("loading",null,"");
  final String current=a.cloud.verifiedAccount();
  try{
   byte[] b=new byte[32];new SecureRandom().nextBytes(b);String nonce=Base64.encodeToString(b,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);
   String hash=hex(MessageDigest.getInstance("SHA-256").digest(nonce.getBytes(StandardCharsets.UTF_8)));
   GetCredentialRequest req=new GetCredentialRequest.Builder().addCredentialOption(new GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).setNonce(hash).build()).build();
   CredentialManager.create(a).getCredentialAsync(a,req,new CancellationSignal(),a.getMainExecutorCompat(),new CredentialManagerCallback<GetCredentialResponse,GetCredentialException>(){
    public void onResult(GetCredentialResponse response){
     signingIn=false;
     try{
      GoogleIdTokenCredential google=GoogleIdTokenCredential.createFrom(response.getCredential().getData());
      if(!current.equalsIgnoreCase(google.getId())||!current.equalsIgnoreCase(a.cloud.verifiedAccount())){statusMessage("login",null,"Choose the same Google account as DevHub");return;}
      String token=google.getIdToken();
      io.execute(()->{try{
       JSONObject body=new JSONObject().put("provider","google").put("id_token",token).put("nonce",nonce);
       acceptSession(new JSONObject(http("POST","/auth/v1/token?grant_type=id_token",body.toString(),null,null)),current);checkProfile();
      }catch(Exception e){clearMemory();statusMessage("login",null,"Community Google sign-in failed: "+safeError(e));}});
     }catch(Exception e){statusMessage("login",null,"Google identity unavailable");}
    }
    public void onError(GetCredentialException e){signingIn=false;statusMessage("login",null,"Google sign-in cancelled or unavailable");}
   });
  }catch(Exception e){signingIn=false;statusMessage("login",null,"Google sign-in unavailable");}
 }
 void status(){if(!configured())return;io.execute(()->{try{ensureSession();checkProfile();}catch(Exception e){statusMessage("login",null,safeError(e));}});}
 private void checkProfile()throws Exception{
  String path="/rest/v1/community_profiles?select=*&id=eq."+uid;
  JSONArray arr=new JSONArray(http("GET",path,null,access,null));
  if(arr.length()==0){statusMessage("roblox",null,"");return;}
  JSONObject p=arr.getJSONObject(0);
  String ban=p.optString("banned_until","");
  if(!p.isNull("banned_until")&&!ban.isEmpty()){
   if(ban.equals("infinity")){statusMessage("banned",null,"Account suspended");return;}
   // Supabase enforces this server-side; compare the returned timestamp for the UI.
   try{if(android.os.Build.VERSION.SDK_INT>=26&&java.time.Instant.parse(ban.replace(" ","T")).isAfter(java.time.Instant.now())){statusMessage("banned",null,"Account suspended");return;}}catch(Exception ignored){}
  }
  statusMessage("ready",p,"");
 }
 void linkRoblox(String token,String localAccount){
  if(!configured())return;
  io.execute(()->{try{
   if(!localAccount.equalsIgnoreCase(a.cloud.verifiedAccount()))return;ensureSession();
   JSONObject input=new JSONObject().put("roblox_access_token",token);
   JSONObject result=new JSONObject(http("POST","/functions/v1/link-roblox",input.toString(),access,null));
   statusMessage("ready",result.getJSONObject("profile"),"");
  }catch(Exception e){statusMessage("roblox",null,"Roblox linking failed: "+safeError(e));}});
 }
 private void acceptSession(JSONObject session,String local)throws Exception{
  JSONObject u=session.getJSONObject("user");String nextEmail=u.getString("email"),nextUid=u.getString("id");
  if(!local.equalsIgnoreCase(nextEmail)||!local.equalsIgnoreCase(a.cloud.verifiedAccount())||!uuid(nextUid))throw new IOException("Account mismatch");
  access=session.getString("access_token");refresh=session.getString("refresh_token");uid=nextUid;email=nextEmail;expires=System.currentTimeMillis()+Math.max(0,session.optLong("expires_in",3600)-60)*1000;
  try{store.edit().putString("session",encrypt(new JSONObject().put("refresh",refresh).put("email",email).toString())).apply();}catch(Exception ignored){}
 }
 private void ensureSession()throws Exception{
  String local=a.cloud.verifiedAccount();if(local.isEmpty())throw new IOException("Google sign-in required");
  if(local.equalsIgnoreCase(email)&&!access.isEmpty()&&expires>System.currentTimeMillis())return;
  if(!local.equalsIgnoreCase(email)){clearMemory();String encrypted=store.getString("session","");if(!encrypted.isEmpty()){try{JSONObject saved=new JSONObject(decrypt(encrypted));if(local.equalsIgnoreCase(saved.getString("email")))refresh=saved.getString("refresh");}catch(Exception ignored){}}}
  if(refresh.isEmpty())throw new IOException("Connect your Google account to the community");
  JSONObject body=new JSONObject().put("refresh_token",refresh);
  acceptSession(new JSONObject(http("POST","/auth/v1/token?grant_type=refresh_token",body.toString(),null,null)),local);
 }
 private void clearMemory(){realtimeGeneration.incrementAndGet();realtime.stop();access="";refresh="";uid="";email="";expires=0;}
 void signOut(){realtimeGeneration.incrementAndGet();realtime.stop();store.edit().clear().apply();io.execute(()->{try{if(!access.isEmpty())http("POST","/auth/v1/logout?scope=local","{}",access,null);}catch(Exception ignored){}clearMemory();});}
 void chatRealtime(String peer,String group){if(closed)return;long generation=realtimeGeneration.incrementAndGet();if((peer==null||peer.isEmpty())&&(group==null||group.isEmpty())){realtime.stop();return;}if(!(uuid(peer)&&!uuid(group)||uuid(group)&&!uuid(peer)))return;io.execute(()->{try{if(generation!=realtimeGeneration.get()||closed)return;ensureSession();if(!closed&&generation==realtimeGeneration.get())realtime.start(uid,peer,group,access);}catch(Exception e){if(generation==realtimeGeneration.get())realtime.stop();}});}
 private static boolean uuid(String v){return v!=null&&v.matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");}
 private static boolean safePath(String path){return path!=null&&path.length()<4000&&!path.contains("\\")&&!path.contains("#")&&!path.contains("\n")&&!path.contains("\r")&&
 (path.matches("^/rest/v1/community_(profiles|posts|reactions|friends|messages|blocks|reports|moderation_log|comments|reviews|groups|group_members|message_reactions)(\\?[^#]*)?$")||
 path.matches("^/rest/v1/rpc/community_(feed|accept_friend|moderate|is_staff|post_cards|review_summary|admin_metrics|group_create|group_manage|presence|chat_presence|chat_delta)(\\?[^#]*)?$")||
 path.matches("^/storage/v1/object/sign/community-media/[a-f0-9-]{36}/[a-f0-9-]{36}\\.(webp|jpg|png|gif|bin|m4a)$"));}
 void request(String id,String method,String path,String body){
  if(!configured()||id==null||!id.matches("[0-9]{1,12}")||!safePath(path)||!Arrays.asList("GET","POST","PATCH","DELETE").contains(method)||body==null||body.length()>24000)return;
  io.execute(()->{try{ensureSession();String result=http(method,path,body.isEmpty()?null:body,access,null);reply(id,true,result);}catch(Exception e){reply(id,false,safeError(e));}});
 }
 void upload(String id,String content,String mime){
  if(!configured()||id==null||!id.matches("[0-9]{1,12}")||content==null||content.length()>2800000||!Arrays.asList("image/webp","image/jpeg","image/png","image/gif","application/octet-stream","audio/mp4").contains(mime))return;
  io.execute(()->{try{
   ensureSession();byte[] raw=Base64.decode(content,Base64.DEFAULT);if(raw.length>(mime.startsWith("image/")?524288:2097152)||raw.length<1)throw new IOException("Attachment exceeds limit");
   String ext=mime.equals("application/octet-stream")?"bin":mime.equals("audio/mp4")?"m4a":mime.equals("image/jpeg")?"jpg":mime.substring(6);
   String path=uid+"/"+UUID.randomUUID()+"."+ext;
   http("POST","/storage/v1/object/"+BUCKET+"/"+path,null,access,new Upload(raw,mime));reply(id,true,new JSONObject().put("path",path).toString());
  }catch(Exception e){reply(id,false,safeError(e));}});
 }
 private void reply(String id,boolean ok,String data){try{emit("communityReply",new JSONObject().put("id",id).put("ok",ok).put("data",data).toString());}catch(Exception ignored){}}
 private static class Upload {final byte[] data;final String mime;Upload(byte[] b,String m){data=b;mime=m;}}
 private static String http(String method,String path,String body,String token,Upload upload)throws Exception{
  HttpURLConnection c=(HttpURLConnection)new java.net.URL(URL+path).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(20000);c.setRequestMethod(method);c.setRequestProperty("apikey",KEY);c.setRequestProperty("Accept","application/json");
  if(token!=null&&!token.isEmpty())c.setRequestProperty("Authorization","Bearer "+token);
  if(path.startsWith("/rest/v1/"))c.setRequestProperty("Prefer","return=representation");
  try{
   if(upload!=null||body!=null){byte[] b=upload!=null?upload.data:body.getBytes(StandardCharsets.UTF_8);c.setDoOutput(true);c.setRequestProperty("Content-Type",upload!=null?upload.mime:"application/json");c.setFixedLengthStreamingMode(b.length);try(OutputStream out=c.getOutputStream()){out.write(b);}}
   int code=c.getResponseCode();if(code<200||code>=300)throw new IOException("Server HTTP "+code);if(code==204)return "null";
   try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2000000)throw new IOException("Response too large");out.write(b,0,n);}String result=out.toString("UTF-8");return result.isEmpty()?"null":result;}
  }finally{c.disconnect();}
 }
 private static String safeError(Exception e){return e instanceof IOException&&e.getMessage()!=null?e.getMessage():"Connection or authentication failed";}
 private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
 private static javax.crypto.SecretKey key()throws Exception{
  KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
  if(ks.containsAlias(ALIAS))return ((KeyStore.SecretKeyEntry)ks.getEntry(ALIAS,null)).getSecretKey();
  KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
  gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());return gen.generateKey();
 }
 private static String encrypt(String value)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());return Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+"."+Base64.encodeToString(c.doFinal(value.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);}
 private static String decrypt(String value)throws Exception{String[] p=value.split("\\.",2);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(p[0],Base64.DEFAULT)));return new String(c.doFinal(Base64.decode(p[1],Base64.DEFAULT)),StandardCharsets.UTF_8);}
 void close(){closed=true;realtime.close();io.shutdownNow();}
}
