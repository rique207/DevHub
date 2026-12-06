package com.devhub.mobile;
import okhttp3.*;
import org.json.*;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
/** Realtime only signals that data changed. REST + RLS remains authoritative. No JWT crosses the JS bridge. */
final class ChatRealtime {
 private final MainActivity activity;
 private final OkHttpClient client=new OkHttpClient.Builder().connectTimeout(12,TimeUnit.SECONDS).readTimeout(0,TimeUnit.SECONDS).pingInterval(30,TimeUnit.SECONDS).build();
 private final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor();
 private final AtomicLong refs=new AtomicLong();
 private WebSocket socket;private String key="",topic="",token="",joinRef="",heartbeatRef="";private long joinedAt=0,lastHeartbeat=0,retryAt=0;private boolean joined=false,closed=false;
 ChatRealtime(MainActivity a){activity=a;timer.scheduleAtFixedRate(this::tick,5,5,TimeUnit.SECONDS);}
 private void emit(String event,String data){activity.send(event,data);}
 private String next(){return Long.toString(refs.incrementAndGet());}
 private JSONObject envelope(String t,String e,JSONObject p,String ref,String jr)throws JSONException{JSONObject x=new JSONObject().put("topic",t).put("event",e).put("payload",p).put("ref",ref);if(jr!=null&&!jr.isEmpty())x.put("join_ref",jr);return x;}
 private synchronized void drop(boolean retry){WebSocket old=socket;socket=null;joined=false;heartbeatRef="";lastHeartbeat=0;if(old!=null)old.cancel();if(retry)retryAt=System.currentTimeMillis()+8000;emit("dmRealtimeState","offline");}
 synchronized void stop(){key="";token="";retryAt=0;drop(false);}
 synchronized void close(){closed=true;stop();timer.shutdownNow();client.dispatcher().executorService().shutdown();client.connectionPool().evictAll();}
 synchronized void start(String uid,String peer,String group,String jwt){
  if(closed||jwt==null||jwt.isEmpty())return;
  boolean isGroup=group!=null&&!group.isEmpty();String desired=(isGroup?"g:"+group:"u:"+peer);
  if(!desired.equals(key)){drop(false);key=desired;retryAt=0;}
  if(socket!=null){if(!jwt.equals(token)){token=jwt;if(joined)try{socket.send(envelope(topic,"access_token",new JSONObject().put("access_token",token),next(),joinRef).toString());}catch(Exception e){drop(true);}}return;}
  if(System.currentTimeMillis()<retryAt)return;
  token=jwt;topic="realtime:devhub-dm-"+UUID.randomUUID();joinRef=next();joinedAt=System.currentTimeMillis();
  try{
   String endpoint=BuildConfig.SUPABASE_URL.replaceFirst("^https://","wss://")+"/realtime/v1/websocket?apikey="+java.net.URLEncoder.encode(BuildConfig.SUPABASE_PUBLISHABLE_KEY,"UTF-8")+"&vsn=1.0.0";
   Request req=new Request.Builder().url(endpoint).build();
   socket=client.newWebSocket(req,new WebSocketListener(){
    @Override public void onOpen(WebSocket ws,Response response){synchronized(ChatRealtime.this){if(ws!=socket){ws.cancel();return;}try{
     JSONArray changes=new JSONArray();String[] filters=isGroup?new String[]{"group_id=eq."+group}:new String[]{"sender=eq."+uid,"recipient=eq."+uid};
     for(String filter:filters)for(String event:new String[]{"INSERT","UPDATE"})changes.put(new JSONObject().put("event",event).put("schema","public").put("table","community_messages").put("filter",filter));
     JSONObject config=new JSONObject().put("broadcast",new JSONObject().put("self",false)).put("presence",new JSONObject().put("enabled",false)).put("postgres_changes",changes).put("private",false);
     ws.send(envelope(topic,"phx_join",new JSONObject().put("config",config).put("access_token",token),joinRef,joinRef).toString());
    }catch(Exception e){drop(true);}}}
    @Override public void onMessage(WebSocket ws,String data){synchronized(ChatRealtime.this){if(ws!=socket||data.length()>250000)return;try{
     JSONObject msg=new JSONObject(data);String event=msg.optString("event"),ref=msg.optString("ref");JSONObject payload=msg.optJSONObject("payload");
     if("phx_reply".equals(event)&&joinRef.equals(ref)){if(payload!=null&&"ok".equals(payload.optString("status"))){joined=true;emit("dmRealtimeState","online");emit("dmChanged",key);}else drop(true);}
     else if("phx_reply".equals(event)&&heartbeatRef.equals(ref))heartbeatRef="";
     else if("postgres_changes".equals(event)&&joined)emit("dmChanged",key);
     else if("phx_error".equals(event)||"phx_close".equals(event))drop(true);
    }catch(Exception ignored){}}}
    @Override public void onFailure(WebSocket ws,Throwable e,Response response){synchronized(ChatRealtime.this){if(ws==socket)drop(true);}}
    @Override public void onClosed(WebSocket ws,int code,String reason){synchronized(ChatRealtime.this){if(ws==socket)drop(true);}}
   });
  }catch(Exception e){drop(true);}
 }
 private synchronized void tick(){if(socket==null||closed)return;long now=System.currentTimeMillis();if(!joined&&now-joinedAt>20000){drop(true);return;}if(!heartbeatRef.isEmpty()&&now-lastHeartbeat>15000){drop(true);return;}if(heartbeatRef.isEmpty()&&now-lastHeartbeat>=20000){try{heartbeatRef=next();lastHeartbeat=now;if(!socket.send(envelope("phoenix","heartbeat",new JSONObject(),heartbeatRef,null).toString()))drop(true);}catch(Exception e){drop(true);}}}
}
