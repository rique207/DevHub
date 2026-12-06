package com.devhub.mobile;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.nl.languageid.LanguageIdentifier;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.common.model.DownloadConditions;
import org.json.JSONObject;
import java.util.concurrent.*;
import java.util.LinkedHashMap;
import java.util.Map;
final class DeviceTranslation {
 private final MainActivity activity;
 private final ExecutorService executor=Executors.newSingleThreadExecutor();
 private final LanguageIdentifier identifier=LanguageIdentification.getClient();
 private final LinkedHashMap<String,Translator> clients=new LinkedHashMap<>(8,0.75f,true);
 private volatile boolean closed=false;
 DeviceTranslation(MainActivity a){activity=a;}
 void request(String id,String source,String target,String text){
  if(closed||id==null||id.length()>60||text==null||text.length()>7000)return;
  try{executor.execute(()->{
   try{
    String dst=TranslateLanguage.fromLanguageTag(target);
    String src=TranslateLanguage.fromLanguageTag("auto".equals(source)?Tasks.await(identifier.identifyLanguage(text),15,TimeUnit.SECONDS):source);
    if(dst==null)throw new IllegalArgumentException("Unsupported language");
    if(src==null||src.equals(dst)||text.trim().isEmpty()){reply(id,text,true);return;}
    String key=src+":"+dst;Translator t=clients.get(key);
    if(t==null){t=Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(dst).build());clients.put(key,t);if(clients.size()>4){Map.Entry<String,Translator> first=clients.entrySet().iterator().next();first.getValue().close();clients.remove(first.getKey());}}
    Tasks.await(t.downloadModelIfNeeded(new DownloadConditions.Builder().build()),100,TimeUnit.SECONDS);
    reply(id,Tasks.await(t.translate(text),30,TimeUnit.SECONDS),true);
   }catch(Exception e){reply(id,text,false);}
  });}catch(RejectedExecutionException ignored){}
 }
 private void reply(String id,String result,boolean ok){if(closed)return;try{activity.send("translation",new JSONObject().put("id",id).put("text",result).put("ok",ok).toString());}catch(Exception ignored){}}
 void close(){closed=true;try{executor.execute(()->{for(Translator t:clients.values())t.close();clients.clear();identifier.close();});}catch(Exception ignored){}executor.shutdown();}
}
