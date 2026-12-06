package com.devhub.mobile;
import android.app.*;import android.app.job.*;import android.os.*;import android.content.*;import android.net.Uri;import android.webkit.*;import android.graphics.Color;import org.json.*;import java.util.concurrent.*;
public class MainActivity extends Activity {
 WebView web; DriveBackup cloud; RobloxAuth roblox; AppUpdater updater; ValueCallback<Uri[]> chooser; String pendingBackup; ExecutorService pool=Executors.newFixedThreadPool(2);
 @Override public void onCreate(Bundle b){super.onCreate(b);cloud=new DriveBackup(this);roblox=new RobloxAuth(this);updater=new AppUpdater(this);WebView.setWebContentsDebuggingEnabled(false);web=new WebView(this);web.setBackgroundColor(Color.rgb(16,18,25));WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowUniversalAccessFromFileURLs(false);s.setAllowFileAccessFromFileURLs(false);s.setAllowContentAccess(true);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);web.setWebViewClient(new WebViewClient(){@Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){if(r.isForMainFrame()){open(r.getUrl().toString());return true;}return false;}@Override public boolean shouldOverrideUrlLoading(WebView w,String url){open(url);return true;}});web.setWebChromeClient(new WebChromeClient(){@Override public boolean onShowFileChooser(WebView w,ValueCallback<Uri[]> cb,FileChooserParams params){if(chooser!=null)chooser.onReceiveValue(null);chooser=cb;try{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("image/*");startActivityForResult(i,77);return true;}catch(Exception e){chooser.onReceiveValue(null);chooser=null;return false;}}});web.addJavascriptInterface(new Bridge(),"Native");setContentView(web);web.loadUrl("file:///android_asset/index.html");roblox.handle(getIntent());}
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);roblox.handle(i);}
 void send(String event,String data){runOnUiThread(()->web.evaluateJavascript("window.nativeEvent("+JSONObject.quote(event)+","+JSONObject.quote(data)+")",null));}
 void open(String url){try{Uri u=Uri.parse(url);if("https".equals(u.getScheme()))startActivity(new Intent(Intent.ACTION_VIEW,u));}catch(Exception ignored){}}
 class Bridge {
  @JavascriptInterface public String cloudAccount(){return cloud.verifiedAccount();}
  @JavascriptInterface public void cloudConnect(String snapshot){runOnUiThread(()->cloud.connect(snapshot));}
  @JavascriptInterface public void cloudSync(String snapshot,String mode){runOnUiThread(()->cloud.sync(snapshot,mode));}
  @JavascriptInterface public void cloudAccept(String id,String snapshot){runOnUiThread(()->cloud.accept(id,snapshot));}
  @JavascriptInterface public void cloudDisconnect(){runOnUiThread(()->cloud.disconnect());}

  @JavascriptInterface public String robloxClient(){return roblox.client();}
  @JavascriptInterface public String robloxResult(){return roblox.takeResult();}
  @JavascriptInterface public void robloxLogin(String id){runOnUiThread(()->roblox.login(id));}
  @JavascriptInterface public void robloxGroups(String id){rb("rbGroups",()->RobloxApi.groups(id));}
  @JavascriptInterface public void robloxGames(String kind,String id){rb("rbGames",()->new JSONObject().put("kind",kind).put("id",id).put("games",RobloxApi.games(kind,id)));}
  @JavascriptInterface public void robloxGame(String id){rb("rbGame",()->RobloxApi.game(id));}
  @JavascriptInterface public void robloxPlace(String id){rb("rbPlace",()->RobloxApi.place(id));}
  @JavascriptInterface public String config(){try{return new JSONObject().put("repo",BuildConfig.REPOSITORY).put("version",BuildConfig.VERSION_NAME).put("code",BuildConfig.VERSION_CODE).toString();}catch(Exception e){return "{}";}}
  @JavascriptInterface public void backup(String json){runOnUiThread(()->{try{pendingBackup=json;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");i.putExtra(Intent.EXTRA_TITLE,"DevHub-backup.json");startActivityForResult(i,78);}catch(Exception e){send("backupError","Could not open file picker");}});}
  @JavascriptInterface public void restore(){runOnUiThread(()->{try{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");startActivityForResult(i,79);}catch(Exception e){send("backupError","Could not open file picker");}});}
  @JavascriptInterface public void browse(String url){runOnUiThread(()->open(url));}
  @JavascriptInterface public void feed(String kind){if(!kind.equals("jobs")&&!kind.equals("portfolio"))return;pool.execute(()->{try{JSONArray a=Network.topics(kind);send(kind,a.toString());}catch(Exception e){send(kind+"Error",e.getMessage());}});}
  @JavascriptInterface public void detail(String id){pool.execute(()->{try{long n=Long.parseLong(id);send("detail",Network.detail(n).put("id",n).toString());}catch(Exception e){send("detailError",String.valueOf(e.getMessage()));}});}
  @JavascriptInterface public void update(){updater.check();}
  @JavascriptInterface public void installUpdate(){runOnUiThread(()->updater.install());}
  @JavascriptInterface public void alerts(boolean enabled){runOnUiThread(()->{JobScheduler j=getSystemService(JobScheduler.class);getSharedPreferences("alerts",0).edit().putBoolean("enabled",enabled).apply();if(!enabled){j.cancel(42);return;}if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},15);j.schedule(new JobInfo.Builder(42,new ComponentName(MainActivity.this,AlertJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(30*60*1000L).setPersisted(true).build());});}
 }
 interface Request {Object run() throws Exception;}
 void rb(String event,Request request){String user=cloud.verifiedAccount();if(user.isEmpty())return;pool.execute(()->{try{Object r=request.run();if(user.equals(cloud.verifiedAccount()))send(event,r.toString());}catch(Exception e){if(user.equals(cloud.verifiedAccount()))send("rbError",event+": "+String.valueOf(e.getMessage()));}});}
 Executor getMainExecutorCompat(){return command->runOnUiThread(command);}
 @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(updater.result(request,result))return;if(cloud.result(request,result,data))return;if(request==77&&chooser!=null){chooser.onReceiveValue(result==RESULT_OK&&data!=null&&data.getData()!=null?new Uri[]{data.getData()}:null);chooser=null;}else if(request==78){String json=pendingBackup;pendingBackup=null;if(result==RESULT_OK&&data!=null&&json!=null){try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){out.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));send("backupOK","");}catch(Exception e){send("backupError","Could not save backup");}}}else if(request==79&&result==RESULT_OK&&data!=null){pool.execute(()->{try(java.io.InputStream in=getContentResolver().openInputStream(data.getData());java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>4000000)throw new java.io.IOException("Backup too large");out.write(b,0,n);}send("restore",out.toString("UTF-8"));}catch(Exception e){send("backupError","Could not read backup");}});}}
 @Override public void onBackPressed(){web.evaluateJavascript("window.appBack()",null);}
 @Override protected void onDestroy(){updater.close();cloud.close();roblox.close();pool.shutdownNow();web.destroy();super.onDestroy();}
}
