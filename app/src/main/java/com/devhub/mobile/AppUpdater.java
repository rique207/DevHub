package com.devhub.mobile;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Only downloads official releases of this package; Android retains final install approval. */
final class AppUpdater {
 private static final int PERMISSION=201, INSTALL=202;
 private static final long LIMIT=100L*1024*1024;
 private final MainActivity a;
 private final ExecutorService io=Executors.newSingleThreadExecutor();
 private final AtomicBoolean busy=new AtomicBoolean(),checking=new AtomicBoolean();
 private volatile boolean closed=false;
 private File ready;
 AppUpdater(MainActivity a){this.a=a;}
 private void emit(String event,String data){if(!closed)a.send(event,data);}
 private void state(String name,int progress,String message){state(name,progress,message,0,0);}
 private void state(String name,int progress,String message,long downloaded,long total){
  try{emit("updateProgress",new JSONObject().put("state",name).put("percent",progress).put("message",message).put("downloaded",downloaded).put("total",total).toString());}catch(Exception ignored){}
 }
 private static String fresh(){return "_dh="+System.currentTimeMillis();}
 private static JSONObject latestApi()throws Exception{
  return parseRelease(Network.get("https://api.github.com/repos/"+BuildConfig.REPOSITORY+"/releases/latest?"+fresh()));
 }
 private static JSONObject parseRelease(JSONObject r)throws Exception{
  if(r.optBoolean("draft")||r.optBoolean("prerelease"))throw new IOException("Not a stable release");
  String tag=r.getString("tag_name");
  if(!tag.matches("build-[0-9]{1,9}"))throw new IOException("Invalid release version");
  int version=Integer.parseInt(tag.substring(6));
  String expected="https://github.com/"+BuildConfig.REPOSITORY+"/releases/download/"+tag+"/DevHub.apk";
  JSONArray assets=r.getJSONArray("assets");
  for(int i=0;i<assets.length();i++){
   JSONObject x=assets.getJSONObject(i);
   if(!"DevHub.apk".equals(x.optString("name")))continue;
   String url=x.optString("browser_download_url"),hash=x.optString("digest");
   long size=x.optLong("size",0);
   if(!expected.equals(url)||size<=0||size>LIMIT)throw new IOException("Release integrity information unavailable");
   String digest=hash.matches("sha256:[a-fA-F0-9]{64}")?hash.substring(7):version>BuildConfig.VERSION_CODE?checksum(tag):"";
   return new JSONObject().put("available",version>BuildConfig.VERSION_CODE).put("tag",tag).put("version",version).put("url",url).put("digest",digest).put("size",size);
  }
  throw new IOException("No signed APK in latest release");
 }
 private static String releaseRoot(){return "https://github.com/"+BuildConfig.REPOSITORY+"/releases";}
 private static HttpURLConnection connect(URL url)throws IOException{
  if(!trusted(url))throw new IOException("Untrusted release host");
  HttpURLConnection c=(HttpURLConnection)url.openConnection();c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-cache");c.setConnectTimeout(12000);c.setReadTimeout(12000);c.setRequestProperty("User-Agent","DevHub Android updater");c.setRequestProperty("Accept-Encoding","identity");return c;
 }
 private static boolean redirect(int status){return status==301||status==302||status==303||status==307||status==308;}
 private static String checksum(String tag)throws Exception{
  URL url=new URL(releaseRoot()+"/download/"+tag+"/DevHub.apk.sha256");
  for(int i=0;i<6;i++){
   HttpURLConnection c=connect(url);
   try{
    int status=c.getResponseCode();
    if(redirect(status)){String next=c.getHeaderField("Location");if(next==null)throw new IOException("Invalid checksum redirect");url=new URL(url,next);continue;}
    if(status!=200)throw new IOException("Checksum HTTP "+status);
    try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
     byte[] b=new byte[512];int n;while((n=in.read(b))!=-1){if(out.size()+n>4096)throw new IOException("Invalid checksum size");out.write(b,0,n);}
     String value=out.toString("UTF-8").trim();java.util.regex.Matcher m=java.util.regex.Pattern.compile("^([a-fA-F0-9]{64})[ \\t]+\\*?DevHub\\.apk$").matcher(value);
     if(!m.matches())throw new IOException("Invalid APK checksum");return m.group(1).toLowerCase(Locale.ROOT);
    }
   }finally{c.disconnect();}
  }
  throw new IOException("Too many checksum redirects");
 }
 private static JSONObject latestWeb()throws Exception{
  URL origin=new URL(releaseRoot()+"/latest?"+fresh());HttpURLConnection c=connect(origin);String tag;
  try{
   int status=c.getResponseCode();if(!redirect(status))throw new IOException("Release page HTTP "+status);
   String next=c.getHeaderField("Location");if(next==null)throw new IOException("Missing release redirect");URL destination=new URL(origin,next);
   String prefix="/"+BuildConfig.REPOSITORY+"/releases/tag/";
   if(!trusted(destination)||!"github.com".equalsIgnoreCase(destination.getHost())||!destination.getPath().startsWith(prefix)||destination.getRef()!=null)throw new IOException("Unexpected release redirect");
   tag=destination.getPath().substring(prefix.length());if(!tag.matches("build-[0-9]{1,9}"))throw new IOException("Invalid release version");
  }finally{c.disconnect();}
  int version=Integer.parseInt(tag.substring(6));boolean available=version>BuildConfig.VERSION_CODE;
  return new JSONObject().put("available",available).put("tag",tag).put("version",version).put("url",releaseRoot()+"/download/"+tag+"/DevHub.apk").put("digest",available?checksum(tag):"").put("size",0);
 }
 // Query the independent GitHub endpoints in parallel; a stale "latest" result
 // cannot suppress a newer verified version from another endpoint.
 private static JSONObject latestList()throws Exception{
  URL url=new URL("https://api.github.com/repos/"+BuildConfig.REPOSITORY+"/releases?per_page=8&"+fresh());
  HttpURLConnection c=(HttpURLConnection)url.openConnection();c.setConnectTimeout(8000);c.setReadTimeout(8000);c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-cache, no-store");c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("User-Agent","DevHub Android updater");
  try{
   if(c.getResponseCode()!=200)throw new IOException("Release list HTTP "+c.getResponseCode());
   try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
    byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>1000000)throw new IOException("Release list too large");out.write(b,0,n);}
    JSONArray rows=new JSONArray(out.toString("UTF-8"));JSONObject best=null;
    for(int i=0;i<rows.length();i++){try{JSONObject candidate=parseRelease(rows.getJSONObject(i));if(best==null||candidate.getInt("version")>best.getInt("version"))best=candidate;}catch(Exception ignored){}}
    if(best==null)throw new IOException("No verified release in list");return best;
   }
  }finally{c.disconnect();}
 }
 static JSONObject latestRelease()throws Exception{
  ExecutorService pool=Executors.newFixedThreadPool(3);
  CompletionService<JSONObject> results=new ExecutorCompletionService<>(pool);
  results.submit(()->latestApi().put("source","release API"));
  results.submit(()->latestWeb().put("source","release redirect"));
  results.submit(()->latestList().put("source","release list"));
  JSONObject best=null;StringBuilder errors=new StringBuilder();long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(18);
  try{
   for(int i=0;i<3;i++){long left=deadline-System.nanoTime();if(left<=0)break;Future<JSONObject> next=results.poll(left,TimeUnit.NANOSECONDS);if(next==null)break;
    try{JSONObject r=next.get();if(best==null||r.getInt("version")>best.getInt("version"))best=r;}catch(ExecutionException e){if(errors.length()>0)errors.append("; ");errors.append(e.getCause()==null?e.getMessage():e.getCause().getMessage());}
   }
   if(best!=null)return best;
   throw new IOException("Update sources unavailable: "+errors);
  }finally{pool.shutdownNow();}
 }
 void check(){
  if(closed||busy.get()||!checking.compareAndSet(false,true))return;
  io.execute(()->{try{emit("update",latestRelease().toString());}catch(Exception e){emit("updateError",String.valueOf(e.getMessage()));}finally{checking.set(false);}});
 }
 void install(){
  if(closed||!busy.compareAndSet(false,true))return;
  state("downloading",-1,"Downloading update…");
  io.execute(()->{
   File tmp=null;
   try{
    JSONObject r=latestRelease();emit("update",r.toString());
    if(!r.getBoolean("available")){state("idle",0,"No update available");busy.set(false);return;}
    File dir=new File(a.getCacheDir(),"updates");if(!dir.exists()&&!dir.mkdirs())throw new IOException("Cannot create update directory");
    File apk=new File(dir,"DevHub.apk");tmp=new File(dir,"DevHub-staged.apk");
    if(tmp.exists())tmp.delete();
    download(r,tmp);
    state("verifying",100,"Verifying update…");
    verify(tmp,r.getInt("version"));
    if(apk.exists()&&!apk.delete())throw new IOException("Cannot replace old download");
    if(!tmp.renameTo(apk))throw new IOException("Cannot prepare APK");
    a.runOnUiThread(()->{if(closed)return;ready=apk;askInstall();});
   }catch(Exception e){if(tmp!=null)tmp.delete();busy.set(false);state("error",0,"Update failed: "+e.getMessage());}
  });
 }
 private static boolean trusted(URL u){
  String h=u.getHost().toLowerCase(Locale.ROOT);
  return "https".equals(u.getProtocol())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&
   (h.equals("github.com")||h.equals("release-assets.githubusercontent.com")||h.equals("objects.githubusercontent.com")||h.equals("github-releases.githubusercontent.com"));
 }
 private void download(JSONObject r,File target)throws Exception{
  URL url=new URL(r.getString("url"));HttpURLConnection c=null;
  try{
   for(int redirects=0;redirects<6;redirects++){
    if(!trusted(url))throw new IOException("Untrusted download host");
    c=(HttpURLConnection)url.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestProperty("User-Agent","DevHub Android updater");c.setRequestProperty("Accept-Encoding","identity");
    int status=c.getResponseCode();
    if(status==301||status==302||status==303||status==307||status==308){String next=c.getHeaderField("Location");c.disconnect();c=null;if(next==null)throw new IOException("Invalid redirect");url=new URL(url,next);continue;}
    if(status!=200)throw new IOException("Download HTTP "+status);
    break;
   }
   if(c==null)throw new IOException("Too many redirects");
   long expected=r.optLong("size",0),total=0;long length=c.getContentLengthLong();if(expected<=0&&length>0)expected=length;if(expected>LIMIT)throw new IOException("APK too large");int last=-2;long lastUpdate=0;state("downloading",expected>0?0:-1,"Downloading update…",0,expected);MessageDigest digest=MessageDigest.getInstance("SHA-256");
   try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(target)){
    byte[] buf=new byte[32768];int n;
    while((n=in.read(buf))!=-1){if(closed||Thread.currentThread().isInterrupted())throw new IOException("Download cancelled");total+=n;if((expected>0&&total>expected)||total>LIMIT)throw new IOException("Unexpected file size");out.write(buf,0,n);digest.update(buf,0,n);int pct=expected>0?(int)(total*100/expected):-1;long now=android.os.SystemClock.elapsedRealtime();if((pct!=last&&now-lastUpdate>=140)||now-lastUpdate>=700||pct==100&&last!=100){last=pct;lastUpdate=now;state("downloading",pct,"Downloading update…",total,expected);}}
    out.getFD().sync();
   }
   if(total<=0||(expected>0&&total!=expected)||!hex(digest.digest()).equalsIgnoreCase(r.getString("digest")))throw new IOException("SHA-256 mismatch");
  }finally{if(c!=null)c.disconnect();}
 }
 private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
 private static Set<String> signers(PackageInfo p)throws Exception{
  Signature[] s=Build.VERSION.SDK_INT>=28?(p.signingInfo==null?null:p.signingInfo.getApkContentsSigners()):p.signatures;
  if(s==null||s.length==0)throw new IOException("No signing certificate");
  Set<String> out=new HashSet<>();for(Signature x:s)out.add(hex(MessageDigest.getInstance("SHA-256").digest(x.toByteArray())));return out;
 }
 private void verify(File file,int version)throws Exception{
  PackageManager pm=a.getPackageManager();
  int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
  PackageInfo archive=pm.getPackageArchiveInfo(file.getAbsolutePath(),flags),installed=pm.getPackageInfo(a.getPackageName(),flags);
  if(archive==null||!a.getPackageName().equals(archive.packageName))throw new IOException("Wrong APK package");
  long code=Build.VERSION.SDK_INT>=28?archive.getLongVersionCode():archive.versionCode;
  if(code!=version||code<=BuildConfig.VERSION_CODE)throw new IOException("Incorrect APK version");
  if(!signers(archive).equals(signers(installed)))throw new IOException("APK signing certificate mismatch");
 }
 private void askInstall(){
  if(closed||ready==null)return;
  try{
   if(Build.VERSION.SDK_INT>=26&&!a.getPackageManager().canRequestPackageInstalls()){
    state("permission",100,"Allow DevHub to install updates in Android settings.");
    a.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())),PERMISSION);return;
   }
   Uri uri=FileProvider.getUriForFile(a,a.getPackageName()+".updates",ready);
   Intent i=new Intent(Intent.ACTION_INSTALL_PACKAGE);i.setData(uri);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);i.putExtra(Intent.EXTRA_RETURN_RESULT,true);
   state("installing",100,"Confirm the Android installation.");
   a.startActivityForResult(i,INSTALL);
  }catch(Exception e){busy.set(false);state("error",0,"Could not open installer: "+e.getMessage());}
 }
 boolean result(int request,int result){
  if(request==PERMISSION){
   if(Build.VERSION.SDK_INT<26||a.getPackageManager().canRequestPackageInstalls()){askInstall();}
   else{busy.set(false);state("error",0,"Installation permission not granted. Tap Update now to try again.");}
   return true;
  }
  if(request==INSTALL){
   busy.set(false);
   if(result!=Activity.RESULT_OK)state("idle",0,"Installation cancelled or not completed.");
   else state("idle",100,"Installation completed.");
   return true;
  }
  return false;
 }
 void close(){closed=true;io.shutdownNow();}
}
