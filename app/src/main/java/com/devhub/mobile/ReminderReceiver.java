package com.devhub.mobile;
import android.app.*;
import android.content.*;
import android.os.*;
import android.net.Uri;
import org.json.*;
import java.util.*;
import java.text.SimpleDateFormat;

public final class ReminderReceiver extends BroadcastReceiver {
 private static final String STORE="calendar_reminders",FIRE="com.devhub.mobile.CALENDAR_REMINDER";
 private static final int ALARM_ID=8300;
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences(STORE,0);}
 private static PendingIntent alarm(Context c){return PendingIntent.getBroadcast(c,ALARM_ID,new Intent(c,ReminderReceiver.class).setAction(FIRE),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
 private static boolean allowed(Context c){NotificationManager nm=c.getSystemService(NotificationManager.class);return nm!=null&&(Build.VERSION.SDK_INT<24||nm.areNotificationsEnabled())&&(Build.VERSION.SDK_INT<33||c.checkSelfPermission("android.permission.POST_NOTIFICATIONS")==android.content.pm.PackageManager.PERMISSION_GRANTED);}
 private static long time(String due,String time,int days)throws Exception {
  SimpleDateFormat fmt=new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.US);fmt.setLenient(false);Date dt=fmt.parse(due+" "+time);
  Calendar cal=Calendar.getInstance();cal.setTime(dt);cal.add(Calendar.DAY_OF_YEAR,-days);return cal.getTimeInMillis();
 }
 static synchronized void sync(Context c,String raw){
  if(raw==null||raw.length()>1000000)return;
  try{JSONObject data=new JSONObject(raw);JSONArray rows=data.getJSONArray("rows");if(rows.length()>2000)return;
   prefs(c).edit().putString("data",data.toString()).commit();reconcile(c,false);
  }catch(Exception ignored){}
 }
 static synchronized void clear(Context c){c.getSystemService(AlarmManager.class).cancel(alarm(c));prefs(c).edit().clear().commit();}
 static synchronized void reconcile(Context c,boolean deliver){
  AlarmManager am=c.getSystemService(AlarmManager.class);if(am==null)return;am.cancel(alarm(c));
  SharedPreferences p=prefs(c);long now=System.currentTimeMillis(),next=Long.MAX_VALUE;
  try{
   JSONObject data=new JSONObject(p.getString("data","{\"rows\":[]}"));JSONArray rows=data.getJSONArray("rows");
   HashSet<String> fired=new HashSet<>(p.getStringSet("fired",Collections.emptySet())),valid=new HashSet<>();
   boolean pt="pt".equals(data.optString("lang"))||data.optString("lang").isEmpty()&&Locale.getDefault().getLanguage().equals("pt");
   for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;String id=row.optString("id"),due=row.optString("due"),t=row.optString("time","09:00");JSONArray offsets=row.optJSONArray("days");if(id.isEmpty()||offsets==null||!due.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")||!t.matches("[0-9]{2}:[0-9]{2}"))continue;
    for(int j=0;j<Math.min(offsets.length(),12);j++){int days=offsets.optInt(j,-1);if(days<0||days>3650)continue;long at;try{at=time(due,t,days);}catch(Exception e){continue;}String key=id+"|"+due+"|"+t+"|"+days;valid.add(key);if(fired.contains(key))continue;
     if(at<=now){if(now-at>24L*60*60*1000){fired.add(key);continue;}if(deliver&&allowed(c)){notifyOne(c,key,row.optString("title"),due,days,pt);fired.add(key);}else if(allowed(c))next=Math.min(next,now+1000);}
     else next=Math.min(next,at);
    }
   }
   fired.retainAll(valid);p.edit().putStringSet("fired",fired).commit();
   if(next!=Long.MAX_VALUE){try{if(Build.VERSION.SDK_INT>=31&&!am.canScheduleExactAlarms())am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,alarm(c));else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,alarm(c));}catch(SecurityException ex){am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,alarm(c));}}
  }catch(Exception ignored){}
 }
 private static void notifyOne(Context c,String key,String title,String due,int days,boolean pt){
  NotificationManager nm=c.getSystemService(NotificationManager.class);String channel="calendar_reminders";
  if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel(channel,pt?"Lembretes do calendário":"Calendar reminders",NotificationManager.IMPORTANCE_HIGH));
  int id=key.hashCode()&0x7fffffff;String msg=days==0?(pt?"Prazo hoje":"Deadline today"):(pt?"Prazo em ":"Deadline in ")+days+(pt?" dia(s)":" day(s)");String shown=due;if(pt&&due.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))shown=due.substring(8,10)+"/"+due.substring(5,7)+"/"+due.substring(0,4);msg+=" · "+shown;
  PendingIntent open=PendingIntent.getActivity(c,id,new Intent(c,MainActivity.class).setAction("com.devhub.mobile.OPEN_CALENDAR"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,channel):new Notification.Builder(c);
  nm.notify("calendar",id,b.setSmallIcon(R.drawable.logo).setContentTitle(title.isEmpty()?"DevHub":title).setContentText(msg).setStyle(new Notification.BigTextStyle().bigText(msg)).setContentIntent(open).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build());
 }
 @Override public void onReceive(Context c,Intent i){reconcile(c,FIRE.equals(i.getAction()));}
}
