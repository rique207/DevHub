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
    reply(id,translateFormatted(t,text),true);
   }catch(Exception e){reply(id,text,false);}
  });}catch(RejectedExecutionException ignored){}
 }
 // Preserve explicit paragraphs, indentation and multi-space separators outside the translation model.
 private String translateFormatted(Translator translator,String text)throws Exception{
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("\\r\\n|\\r|\\n|\\t+| {2,}").matcher(text);
  StringBuilder result=new StringBuilder();int start=0,segments=0;long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(45);
  while(m.find()){
   if(++segments>160)throw new IllegalArgumentException("Text has too many formatting segments");
   appendTranslated(result,translator,text.substring(start,m.start()),deadline);
   result.append(m.group());start=m.end();
  }
  appendTranslated(result,translator,text.substring(start),deadline);return result.toString();
 }
 private void appendTranslated(StringBuilder out,Translator translator,String part,long deadline)throws Exception{
  int left=0,right=part.length();while(left<right&&Character.isWhitespace(part.charAt(left)))left++;while(right>left&&Character.isWhitespace(part.charAt(right-1)))right--;
  out.append(part,0,left);if(left<right){long remain=deadline-System.nanoTime();if(remain<=0)throw new TimeoutException("Translation deadline");String value=Tasks.await(translator.translate(part.substring(left,right)),Math.max(1,TimeUnit.NANOSECONDS.toMillis(remain)),TimeUnit.MILLISECONDS);out.append(value.trim());}out.append(part,right,part.length());
 }
 private void reply(String id,String result,boolean ok){if(closed)return;try{activity.send("translation",new JSONObject().put("id",id).put("text",result).put("ok",ok).toString());}catch(Exception ignored){}}
 void close(){closed=true;try{executor.execute(()->{for(Translator t:clients.values())t.close();clients.clear();identifier.close();});}catch(Exception ignored){}executor.shutdown();}
}
