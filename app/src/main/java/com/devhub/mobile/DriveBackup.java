package com.devhub.mobile;

import android.accounts.Account;
import android.accounts.AccountManager;
import com.google.android.gms.common.AccountPicker;
import androidx.credentials.*;
import androidx.credentials.exceptions.GetCredentialException;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Private, account-scoped backups. No credentials or access tokens exposed to the WebView. */
final class DriveBackup {
 private static final String SCOPE="https://www.googleapis.com/auth/drive.appdata";
 private static final String API="https://www.googleapis.com/drive/v3/files";
 private static final String UPLOAD="https://www.googleapis.com/upload/drive/v3/files";
 private static final String NAME="devhub-backup-v1.json";
 private static final int PICK=180, AUTH=181, LIMIT=8*1024*1024;
 private final MainActivity activity;
 private final SharedPreferences prefs;
 private final ExecutorService io=Executors.newSingleThreadExecutor();
 private final Handler handler=new Handler(Looper.getMainLooper());
 private boolean busy, closed;
 private String snapshot="", mode="auto", queued=null;
 DriveBackup(MainActivity a){activity=a;prefs=a.getSharedPreferences("drive_backup",0);}
 String account(){return prefs.getString("account","");}
 String verifiedAccount(){return prefs.getBoolean("verified",false)?account():"";}
 void emit(String event,String data){if(!closed)activity.send(event,data);}
 void connect(String data){
  if(busy)return;
  snapshot="";mode="login";busy=true;
  try {
   if(!BuildConfig.GOOGLE_WEB_CLIENT_ID.isEmpty()){
    GetCredentialRequest request=new GetCredentialRequest.Builder().addCredentialOption(new GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()).build();
    CredentialManager.create(activity).getCredentialAsync(activity,request,new android.os.CancellationSignal(),activity.getMainExecutorCompat(),new CredentialManagerCallback<GetCredentialResponse,GetCredentialException>(){
      public void onResult(GetCredentialResponse response){try{Credential credential=response.getCredential();GoogleIdTokenCredential google=GoogleIdTokenCredential.createFrom(credential.getData());selectAccount(google.getId());}catch(Exception e){fail("Could not read Google account");}}
      public void onError(GetCredentialException e){fail("Google sign-in cancelled or unavailable: "+e.getMessage());}
    });
   }else{
    Intent i=AccountPicker.newChooseAccountIntent(new AccountPicker.AccountChooserOptions.Builder().setAllowableAccountsTypes(java.util.Collections.singletonList("com.google")).setAlwaysShowAccountPicker(true).build());
    activity.startActivityForResult(i,PICK);
   }
  }catch(Exception e){fail("Google account picker is unavailable");}
 }
 void disconnect(){if(busy){emit("cloudError","Wait until the current backup finishes");return;}
  prefs.edit().clear().apply();queued=null;emit("cloudSignedOut","");if(!BuildConfig.GOOGLE_WEB_CLIENT_ID.isEmpty()){try{CredentialManager.create(activity).clearCredentialStateAsync(new ClearCredentialStateRequest(),null,activity.getMainExecutorCompat(),new CredentialManagerCallback<Void,androidx.credentials.exceptions.ClearCredentialException>(){public void onResult(Void v){}public void onError(androidx.credentials.exceptions.ClearCredentialException e){}});}catch(Exception ignored){}}
 }
 void sync(String data,String how){
  if(closed||verifiedAccount().isEmpty())return;
  if(!how.equals("auto")&&!how.equals("manual")&&!how.equals("restore")&&!how.equals("force"))return;
  if(busy){if(how.equals("auto"))queued=data;else emit("cloudError","A backup is already in progress");return;}
  if(data.getBytes(StandardCharsets.UTF_8).length>LIMIT){fail("Backup is too large");return;}
  snapshot=data;mode=how;busy=true;authorize();
 }
 private void authorize(){
  emit("cloudStatus","Checking Google Drive…");
  try{
   AuthorizationRequest request=AuthorizationRequest.builder()
      .setAccount(new Account(account(),"com.google"))
      .setRequestedScopes(Collections.singletonList(new Scope(SCOPE))).build();
   Identity.getAuthorizationClient(activity).authorize(request)
    .addOnSuccessListener(activity,res->{
      if(res.hasResolution()){
       if(mode.equals("auto")){fail("Open Settings and tap Sync now to renew Google access");return;}
       try{activity.startIntentSenderForResult(res.getPendingIntent().getIntentSender(),AUTH,null,0,0,0);}
       catch(Exception e){fail("Could not open Google authorization");}
      }else authorized(res);
    }).addOnFailureListener(activity,e->fail("Google authorization failed: "+e.getMessage()));
  }catch(Exception e){fail("Google Play services unavailable: "+e.getMessage());}
 }
 boolean result(int request,int result,Intent data){
  if(request!=PICK&&request!=AUTH)return false;
  if(result!=Activity.RESULT_OK||data==null){fail("Google authorization cancelled");return true;}
  if(request==PICK){
   String email=data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME);
   if(email==null||email.isEmpty()){fail("No Google account selected");return true;}
   selectAccount(email);
  }else{
   try{authorized(Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data));}
   catch(Exception e){fail("Google authorization failed: "+e.getMessage());}
  }
  return true;
 }
 private void selectAccount(String email){if(email==null||email.isEmpty()){fail("No Google account selected");return;}if(!email.equals(account()))prefs.edit().clear().putString("account",email).apply();authorize();}
 private void authorized(AuthorizationResult result){
  String token=result.getAccessToken();
  if(token==null||token.isEmpty()){fail("Google did not grant Drive access");return;}
  final String data=snapshot, action=mode, user=account();
  io.execute(()->{
   try{
    JSONArray list=files(token);
    JSONObject latest=list.length()==0?null:list.getJSONObject(0);
    String id=latest==null?"":latest.getString("id"), baseline=prefs.getString("remoteId","");
    if(action.equals("login")){
     JSONObject login=new JSONObject().put("email",user);
     if(!id.isEmpty()){String remote=request("GET",API+"/"+id+"?alt=media",token,null,null);new JSONObject(remote);login.put("id",id).put("data",remote);}
     prefs.edit().putBoolean("verified",true).apply();
     emit("cloudLogin",login.toString());finish();return;
    }
    String hash=digest(data);
    if(!id.isEmpty()&&(action.equals("restore")||(!id.equals(baseline)&&!action.equals("force")))){
     String remote=request("GET",API+"/"+id+"?alt=media",token,null,null);
     new JSONObject(remote); // validate JSON before sending to the local UI
     emit("cloudRemote",new JSONObject().put("id",id).put("data",remote).toString());
     finish();return;
    }
    if(action.equals("restore")&&id.isEmpty()){emit("cloudStatus","No backup found");finish();return;}
    if(id.equals(baseline)&&!id.isEmpty()&&hash.equals(prefs.getString("hash",""))&&!action.equals("force")){
     emit("cloudStatus","Backup up to date");finish();return;
    }
    String boundary="devhub"+java.util.UUID.randomUUID().toString().replace("-","");
    JSONObject meta=new JSONObject().put("name",NAME).put("parents",new JSONArray().put("appDataFolder"));
    String payload="--"+boundary+"\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"+meta+"\r\n--"+boundary+"\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"+data+"\r\n--"+boundary+"--\r\n";
    JSONObject created=new JSONObject(request("POST",UPLOAD+"?uploadType=multipart&fields=id",token,"multipart/related; boundary="+boundary,payload));
    if(!user.equals(account())){finish();return;}
    prefs.edit().putString("remoteId",created.getString("id")).putString("hash",hash).apply();
    emit("cloudStatus","Backup saved · "+new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",java.util.Locale.US).format(new java.util.Date()));
    // Keep the new snapshot and two previous successful versions. Never delete on an unsuccessful upload.
    for(int i=2;i<list.length();i++){try{request("DELETE",API+"/"+list.getJSONObject(i).getString("id"),token,null,null);}catch(Exception ignored){}}
    finish();
   }catch(Exception e){fail("Drive backup failed: "+e.getMessage());}
  });
 }
 void accept(String id,String data){
  try{prefs.edit().putString("remoteId",id).putString("hash",digest(data)).apply();emit("cloudStatus","Backup restored");}
  catch(Exception e){emit("cloudError","Could not record restored backup");}
 }
 private JSONArray files(String token)throws Exception{
  String q=URLEncoder.encode("name = '"+NAME+"' and trashed = false","UTF-8");
  String fields=URLEncoder.encode("nextPageToken,files(id,createdTime)","UTF-8");
  String base=API+"?spaces=appDataFolder&q="+q+"&fields="+fields+"&orderBy=createdTime%20desc&pageSize=100";
  return new JSONObject(request("GET",base,token,null,null)).getJSONArray("files");
 }
 private static String digest(String value)throws Exception{
  byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
  return android.util.Base64.encodeToString(bytes,android.util.Base64.NO_WRAP);
 }
 private static String request(String method,String url,String token,String type,String body)throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
  c.setConnectTimeout(15000);c.setReadTimeout(20000);c.setRequestMethod(method);
  c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Accept","application/json");
  try{
   if(body!=null){byte[] b=body.getBytes(StandardCharsets.UTF_8);c.setDoOutput(true);c.setRequestProperty("Content-Type",type);c.setFixedLengthStreamingMode(b.length);try(OutputStream out=c.getOutputStream()){out.write(b);}}
   int code=c.getResponseCode();if(code<200||code>=300)throw new IOException("HTTP "+code);
   if(code==204)return "";
   try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>LIMIT)throw new IOException("Backup too large");out.write(b,0,n);}return out.toString("UTF-8");}
  }finally{c.disconnect();}
 }
 private void fail(String message){emit("cloudError",message);finish();}
 private void finish(){handler.post(()->{busy=false;if(queued!=null&&!closed){String d=queued;queued=null;handler.postDelayed(()->sync(d,"auto"),1200);}});}
 void close(){closed=true;handler.removeCallbacksAndMessages(null);io.shutdownNow();}
}
