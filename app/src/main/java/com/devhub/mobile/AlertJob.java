package com.devhub.mobile;
import android.app.*;import android.app.job.*;import android.content.*;import android.os.*;import org.json.*;import java.util.Locale;
public class AlertJob extends JobService {
 private static final java.util.concurrent.atomic.AtomicBoolean RUNNING=new java.util.concurrent.atomic.AtomicBoolean(false);
 private final java.util.concurrent.ConcurrentHashMap<Integer,Thread> workers=new java.util.concurrent.ConcurrentHashMap<>();
 static void requestSoon(Context c){SharedPreferences p=c.getSharedPreferences("alerts",0);if(!p.getBoolean("enabled",false)||System.currentTimeMillis()-p.getLong("last_started",0)<120000)return;JobScheduler j=c.getSystemService(JobScheduler.class);if(j!=null&&j.getPendingJob(48)==null)j.schedule(new JobInfo.Builder(48,new ComponentName(c,AlertJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setOverrideDeadline(0).build());}
 private boolean enabled(){return !Thread.currentThread().isInterrupted()&&getSharedPreferences("alerts",0).getBoolean("enabled",false);}
 private String account(){SharedPreferences p=getSharedPreferences("drive_backup",0);return p.getBoolean("verified",false)?p.getString("account",""):"";}
 private String txt(String en,String pt){return getSharedPreferences("alerts",0).getString("language",Locale.getDefault().getLanguage()).equals("pt")?pt:en;}
 private void notifyAlert(int id,String channel,String channelName,String message){if(!enabled()||account().isEmpty())return;NotificationManager nm=getSystemService(NotificationManager.class);if(Build.VERSION.SDK_INT>=24&&!nm.areNotificationsEnabled())return;if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel(channel,channelName,NotificationManager.IMPORTANCE_DEFAULT));Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,channel):new Notification.Builder(this);PendingIntent pi=PendingIntent.getActivity(this,id,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);nm.notify(id,b.setSmallIcon(R.drawable.logo).setContentTitle("DevHub").setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message)).setContentIntent(pi).setAutoCancel(true).build());}
 private void topics(String kind,int notificationId,String channel,String en,String pt)throws Exception{
  if(!enabled())return;SharedPreferences p=getSharedPreferences("alerts",0);String key="topic_"+kind;JSONArray rows=Network.topics(kind);long last=p.getLong(key,0),max=last;int count=0;for(int i=0;i<rows.length();i++){long id=rows.getJSONObject(i).getLong("id");if(id>last)count++;max=Math.max(max,id);}
  if(last>0&&count>0)notifyAlert(notificationId,channel,txt(en,pt),count+" "+txt(en,pt));
  p.edit().putLong(key,max).apply();
 }
 private void updates()throws Exception{
  if(!enabled())return;SharedPreferences p=getSharedPreferences("alerts",0);JSONObject release=AppUpdater.latestRelease();String tag=release.optString("tag");if(!tag.matches("build-[0-9]{1,9}"))return;int version=Integer.parseInt(tag.substring(6));if(version>BuildConfig.VERSION_CODE&&version>p.getInt("update_notified",0)){notifyAlert(45,"app_updates",txt("App updates","Atualizações"),txt("A new DevHub update is available.","Uma nova atualização do DevHub está disponível."));p.edit().putInt("update_notified",version).apply();}
 }
 private void activity()throws Exception{
  String account=account();if(account.isEmpty()||!enabled())return;SharedPreferences p=getSharedPreferences("alerts",0);String suffix=Integer.toHexString(account.toLowerCase(Locale.ROOT).hashCode()),key="activity_"+suffix;String previous=p.getString(key,"");
  String baseline=previous.isEmpty()?new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX",Locale.US).format(new java.util.Date()):previous;
  JSONObject result=CommunityClient.backgroundActivity(this,baseline);if(result==null||!enabled()||!account.equals(account()))return;
  int posts=result.optInt("posts",0),reviews=result.optInt("reviews",0),jobs=result.optInt("jobs",0);
  if(!previous.isEmpty()){if(jobs>0)notifyAlert(47,"devhub_jobs",txt("DevHub recruitment","Recrutamentos DevHub"),jobs+" "+txt("new recruitment listings","novos recrutamentos"));if(posts>0)notifyAlert(43,"followed_posts",txt("Followed posts","Publicações de quem você segue"),posts+" "+txt("new portfolios from developers you follow","novos portfólios de desenvolvedores que você segue"));if(reviews>0)notifyAlert(44,"reviews",txt("Profile reviews","Avaliações do perfil"),reviews+" "+txt("new reviews on your profile","novas avaliações no seu perfil"));}
  String measured=result.optString("measured_at","");if(!measured.isEmpty())p.edit().putString(key,measured).apply();
 }
 @Override public boolean onStartJob(JobParameters params){if(!RUNNING.compareAndSet(false,true))return false;getSharedPreferences("alerts",0).edit().putLong("last_started",System.currentTimeMillis()).apply();Thread worker=new Thread(()->{try{if(enabled()&&!account().isEmpty()){try{topics("jobs",42,"jobs","new job listings","novas oportunidades");}catch(Exception ignored){}try{topics("news",46,"roblox_news","new Roblox updates","novidades do Roblox");}catch(Exception ignored){}try{activity();}catch(Exception ignored){}try{updates();}catch(Exception ignored){}}}finally{workers.remove(params.getJobId());RUNNING.set(false);jobFinished(params,false);}},"DevHub-alerts");workers.put(params.getJobId(),worker);worker.start();return true;}
 @Override public boolean onStopJob(JobParameters p){Thread worker=workers.get(p.getJobId());if(worker!=null)worker.interrupt();return true;}
}
