package com.devhub.mobile;
import android.app.*;import android.app.job.*;import android.os.*;import android.content.*;import android.net.Uri;import android.webkit.*;import android.graphics.Color;import org.json.*;import java.util.concurrent.*;
public class MainActivity extends Activity {
 WebView web; DriveBackup cloud; RobloxAuth roblox; AppUpdater updater; CommunityClient community; DeviceTranslation translation; ValueCallback<Uri[]> chooser; String pendingBackup; ExecutorService pool=Executors.newFixedThreadPool(2);
 @Override public void onCreate(Bundle b){super.onCreate(b);cloud=new DriveBackup(this);roblox=new RobloxAuth(this);updater=new AppUpdater(this);community=new CommunityClient(this);translation=new DeviceTranslation(this);WebView.setWebContentsDebuggingEnabled(false);web=new WebView(this);web.setBackgroundColor(Color.rgb(12,13,16));getWindow().setStatusBarColor(Color.rgb(12,13,16));getWindow().setNavigationBarColor(Color.rgb(12,13,16));if(Build.VERSION.SDK_INT>=29){getWindow().setStatusBarContrastEnforced(false);getWindow().setNavigationBarContrastEnforced(false);}WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowUniversalAccessFromFileURLs(false);s.setAllowFileAccessFromFileURLs(false);s.setAllowContentAccess(true);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);web.setWebViewClient(new WebViewClient(){@Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){if(r.isForMainFrame()){open(r.getUrl().toString());return true;}return false;}@Override public boolean shouldOverrideUrlLoading(WebView w,String url){open(url);return true;}});web.setWebChromeClient(new WebChromeClient(){@Override public boolean onShowFileChooser(WebView w,ValueCallback<Uri[]> cb,FileChooserParams params){if(chooser!=null)chooser.onReceiveValue(null);chooser=cb;try{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("image/*");startActivityForResult(i,77);return true;}catch(Exception e){chooser.onReceiveValue(null);chooser=null;return false;}}});web.addJavascriptInterface(new Bridge(),"Native");setContentView(web);web.loadUrl("file:///android_asset/index.html");roblox.handle(getIntent());}
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);roblox.handle(i);}
 void send(String event,String data){runOnUiThread(()->{if(!isDestroyed()&&web!=null)web.evaluateJavascript("window.nativeEvent&&window.nativeEvent("+JSONObject.quote(event)+","+JSONObject.quote(data==null?"":data)+")",null);});}
 private void applyPalette(String requested){String theme=requested==null?"dark":requested;int color;boolean light;switch(theme){case "dark": color=Color.parseColor("#0c0d10"); light=false; break;
case "light": color=Color.parseColor("#f5f6f8"); light=true; break;
case "midnight": color=Color.parseColor("#08090d"); light=false; break;
case "ocean": color=Color.parseColor("#101b28"); light=false; break;
case "amoled": color=Color.parseColor("#000000"); light=false; break;
case "rose": color=Color.parseColor("#20121c"); light=false; break;
case "sunset": color=Color.parseColor("#211712"); light=false; break;
case "forest": color=Color.parseColor("#0d1b14"); light=false; break;
case "lavender": color=Color.parseColor("#f4effb"); light=true; break;
case "sand": color=Color.parseColor("#f6f0e5"); light=true; break;
case "cherry": color=Color.parseColor("#210d15"); light=false; break;
case "ice": color=Color.parseColor("#eef6fc"); light=true; break; default:theme="dark";color=Color.parseColor("#0c0d10");light=false;}getWindow().setStatusBarColor(color);getWindow().setNavigationBarColor(color);web.setBackgroundColor(color);int flags=light?ViewFlags.STATUS:0;if(light&&Build.VERSION.SDK_INT>=26)flags|=ViewFlags.NAV;getWindow().getDecorView().setSystemUiVisibility(flags);updateLauncher(theme);}
 private void updateLauncher(String selected){android.content.pm.PackageManager pm=getPackageManager();String[] themes={"dark","light","midnight","ocean","amoled","rose","sunset","forest","lavender","sand","cherry","ice"};try{for(int pass=0;pass<2;pass++){for(String t:themes){boolean enabled=t.equals(selected);if(enabled!=(pass==0))continue;ComponentName c=new ComponentName(this,getPackageName()+".Launcher"+Character.toUpperCase(t.charAt(0))+t.substring(1));int state=pm.getComponentEnabledSetting(c),desired=enabled?android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED:android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED;if(state==desired||(state==android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT&&enabled==t.equals("dark")))continue;pm.setComponentEnabledSetting(c,desired,android.content.pm.PackageManager.DONT_KILL_APP);}}}catch(Exception ignored){}}
 void open(String url){try{Uri u=Uri.parse(url);if("https".equals(u.getScheme()))startActivity(new Intent(Intent.ACTION_VIEW,u));}catch(Exception ignored){}}
 class Bridge {
  // Read only the fixed app icon set. Keep the existing WebView origin and storage intact.
  @JavascriptInterface public String iconAssets(){JSONObject result=new JSONObject();String[] names={"home","community","jobs","plan","profile","settings","bookmark","share","arrow","external","refresh","news","check","plus","close","search","heart","repost","hype","more","image","calc","back","messages","people","friends","translate","heart-filled","hype-filled","roblox","moon","bell","cloud","download","upload","log-out","shield","github","pencil","chevron-right","hard-drive","info"};for(String name:names){boolean brand=name.equals("roblox");String path="icons/"+(brand?"roblox-official.png":name+".svg");try(java.io.InputStream in=getAssets().open(path);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){byte[] chunk=new byte[4096];int n;while((n=in.read(chunk))!=-1){if(out.size()+n>131072)throw new java.io.IOException("Icon too large");out.write(chunk,0,n);}result.put(name,"data:image/"+(brand?"png":"svg+xml")+";base64,"+android.util.Base64.encodeToString(out.toByteArray(),android.util.Base64.NO_WRAP));}catch(Exception ignored){}}return result.toString();}

  @JavascriptInterface public String cloudAccount(){return cloud.verifiedAccount();}
  @JavascriptInterface public void cloudConnect(String snapshot){runOnUiThread(()->cloud.connect(snapshot));}
  @JavascriptInterface public void cloudSync(String snapshot,String mode){runOnUiThread(()->cloud.sync(snapshot,mode));}
  @JavascriptInterface public void cloudAccept(String id,String snapshot){runOnUiThread(()->cloud.accept(id,snapshot));}
  @JavascriptInterface public void cloudDisconnect(){runOnUiThread(()->{community.signOut();cloud.disconnect();});}

  @JavascriptInterface public void translateText(String id,String source,String target,String text){translation.request(id,source,target,text);}
  @JavascriptInterface public boolean communityReady(){return community.configured();}
  @JavascriptInterface public String communityOrigin(){return BuildConfig.SUPABASE_URL;}
  @JavascriptInterface public void communitySignIn(){runOnUiThread(()->community.login());}
  @JavascriptInterface public void communityStatus(){community.status();}
  @JavascriptInterface public void communityRequest(String id,String method,String path,String body){community.request(id,method,path,body);}
  @JavascriptInterface public void communityUpload(String id,String content,String mime){community.upload(id,content,mime);}
  @JavascriptInterface public void communityLink(){runOnUiThread(()->roblox.login(roblox.client()));}
  @JavascriptInterface public boolean robloxReady(){return !roblox.client().isEmpty();}
  @JavascriptInterface public void theme(String theme){runOnUiThread(()->applyPalette(theme));}

  @JavascriptInterface public void share(String url){runOnUiThread(()->{if(!url.startsWith("https://devforum.roblox.com/t/"))return;Intent i=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,url);startActivity(Intent.createChooser(i,null));});}
  @JavascriptInterface public String robloxResult(){return roblox.takeResult();}
  @JavascriptInterface public void robloxLogin(){runOnUiThread(()->roblox.login(roblox.client()));}
  @JavascriptInterface public void robloxGroups(String id){rb("rbGroups",()->RobloxApi.groups(id));}
  @JavascriptInterface public void robloxGames(String kind,String id){rb("rbGames",()->new JSONObject().put("kind",kind).put("id",id).put("games",RobloxApi.games(kind,id)));}
  @JavascriptInterface public void robloxGame(String id){rb("rbGame",()->RobloxApi.game(id));}
  @JavascriptInterface public void robloxPlace(String id){rb("rbPlace",()->RobloxApi.place(id));}
  @JavascriptInterface public String config(){try{return new JSONObject().put("repo",BuildConfig.REPOSITORY).put("version",BuildConfig.VERSION_NAME).put("code",BuildConfig.VERSION_CODE).toString();}catch(Exception e){return "{}";}}
  @JavascriptInterface public void backup(String json){runOnUiThread(()->{try{pendingBackup=json;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");i.putExtra(Intent.EXTRA_TITLE,"DevHub-backup.json");startActivityForResult(i,78);}catch(Exception e){send("backupError","Could not open file picker");}});}
  @JavascriptInterface public void restore(){runOnUiThread(()->{try{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");startActivityForResult(i,79);}catch(Exception e){send("backupError","Could not open file picker");}});}
  @JavascriptInterface public void browse(String url){runOnUiThread(()->open(url));}
  @JavascriptInterface public void feed(String kind){if(!kind.equals("jobs")&&!kind.equals("portfolio")&&!kind.equals("news"))return;pool.execute(()->{try{JSONArray a=Network.topics(kind);send(kind,a.toString());}catch(Exception e){send(kind+"Error",e.getMessage());}});}
  @JavascriptInterface public void detail(String id){pool.execute(()->{try{long n=Long.parseLong(id);send("detail",Network.detail(n).put("id",n).toString());}catch(Exception e){send("detailError",String.valueOf(e.getMessage()));}});}
  @JavascriptInterface public void update(){updater.check();}
  @JavascriptInterface public void installUpdate(){runOnUiThread(()->updater.install());}
  @JavascriptInterface public void alerts(boolean enabled){runOnUiThread(()->{JobScheduler j=getSystemService(JobScheduler.class);getSharedPreferences("alerts",0).edit().putBoolean("enabled",enabled).apply();if(!enabled){j.cancel(42);return;}if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},15);j.schedule(new JobInfo.Builder(42,new ComponentName(MainActivity.this,AlertJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(30*60*1000L).setPersisted(true).build());});}
 }
 static final class ViewFlags {static final int STATUS=android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR,NAV=android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;}
 interface Request {Object run() throws Exception;}
 void rb(String event,Request request){String user=cloud.verifiedAccount();if(user.isEmpty())return;pool.execute(()->{try{Object r=request.run();if(user.equals(cloud.verifiedAccount()))send(event,r.toString());}catch(Exception e){if(user.equals(cloud.verifiedAccount()))send("rbError",event+": "+String.valueOf(e.getMessage()));}});}
 Executor getMainExecutorCompat(){return command->runOnUiThread(command);}
 @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(updater.result(request,result))return;if(cloud.result(request,result,data))return;if(request==77&&chooser!=null){chooser.onReceiveValue(result==RESULT_OK&&data!=null&&data.getData()!=null?new Uri[]{data.getData()}:null);chooser=null;}else if(request==78){String json=pendingBackup;pendingBackup=null;if(result==RESULT_OK&&data!=null&&json!=null){try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){out.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));send("backupOK","");}catch(Exception e){send("backupError","Could not save backup");}}}else if(request==79&&result==RESULT_OK&&data!=null){pool.execute(()->{try(java.io.InputStream in=getContentResolver().openInputStream(data.getData());java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>4000000)throw new java.io.IOException("Backup too large");out.write(b,0,n);}send("restore",out.toString("UTF-8"));}catch(Exception e){send("backupError","Could not read backup");}});}}
 @Override public void onBackPressed(){web.evaluateJavascript("window.appBack()",null);}
 @Override protected void onDestroy(){translation.close();community.close();updater.close();cloud.close();roblox.close();pool.shutdownNow();web.destroy();super.onDestroy();}
}
