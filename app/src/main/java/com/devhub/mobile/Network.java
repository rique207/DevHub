package com.devhub.mobile;
import java.net.*;import java.io.*;import java.nio.charset.StandardCharsets;
import org.json.*;
final class Network {
 static final String FORUM="https://devforum.roblox.com";
 static String endpoint(String kind){if("news".equals(kind))return FORUM+"/c/updates/announcements/36/l/latest.json";return FORUM+"/c/collaboration/"+(kind.equals("jobs")?"recruitment/82":"portfolios/83")+"/l/latest.json";}
 static JSONObject get(String address) throws Exception {
  HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection(); c.setConnectTimeout(12000);c.setReadTimeout(12000);c.setRequestProperty("Accept","application/json");if(address.startsWith("https://api.github.com/")){c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-cache");}c.setRequestProperty("User-Agent","DevHub/1.0 (Android; public feed reader)");
  try {if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());try(InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>4000000)throw new IOException("Response too large");out.write(b,0,n);}return new JSONObject(out.toString("UTF-8"));}}finally{c.disconnect();}
 }
 static JSONArray topics(String kind)throws Exception{return topicsFrom(get(endpoint(kind)));}
 static JSONObject portfolioPage(int page)throws Exception{
  if(page<0||page>100000)throw new IOException("Invalid forum page");
  JSONObject root=get(endpoint("portfolio")+(page==0?"":"?page="+page));
  JSONObject topicList=root.getJSONObject("topic_list");JSONArray raw=topicList.getJSONArray("topics");
  String more=topicList.optString("more_topics_url","");int next=-1;
  if(raw.length()>0&&!more.isEmpty()&&!"null".equals(more)){
   java.util.regex.Matcher match=java.util.regex.Pattern.compile("(?:[?&])page=([0-9]+)(?:&|$)").matcher(more);
   if(match.find()){try{int value=Integer.parseInt(match.group(1));if(value>page&&value<=100000)next=value;}catch(NumberFormatException ignored){}}
   else next=page+1;
  }
  String fingerprint=raw.length()==0?"":raw.getJSONObject(0).optString("id")+":"+raw.getJSONObject(raw.length()-1).optString("id")+":"+raw.length();
  return new JSONObject().put("page",page).put("next",next).put("fingerprint",fingerprint).put("items",topicsFrom(root));
 }
 static JSONArray topicsFrom(JSONObject root)throws Exception{
  JSONArray list=root.getJSONObject("topic_list").getJSONArray("topics"),out=new JSONArray();JSONObject users=new JSONObject();JSONArray u=root.optJSONArray("users");if(u!=null)for(int i=0;i<u.length();i++){JSONObject p=u.getJSONObject(i);users.put(p.optString("id"),p);}
  for(int i=0;i<list.length();i++){JSONObject t=list.getJSONObject(i);if(t.optBoolean("pinned")||t.optBoolean("closed")||t.optBoolean("archived"))continue;JSONObject x=new JSONObject();x.put("id",t.getLong("id"));x.put("title",t.optString("title"));x.put("date",t.optString("created_at"));x.put("tags",t.optJSONArray("tags"));x.put("excerpt",t.optString("excerpt"));String img=t.optString("image_url", "");if(img.startsWith("https://"))x.put("image",img);else if(img.startsWith("//"))x.put("image","https:"+img);JSONArray posters=t.optJSONArray("posters");if(posters!=null&&posters.length()>0){JSONObject author=null;for(int j=0;j<posters.length();j++){JSONObject poster=posters.getJSONObject(j);if(j==0||poster.optString("description").toLowerCase(java.util.Locale.ROOT).contains("original poster"))author=users.optJSONObject(poster.optString("user_id"));if(poster.optString("description").toLowerCase(java.util.Locale.ROOT).contains("original poster"))break;}if(author!=null){x.put("author",author.optString("username","DevForum"));String av=author.optString("avatar_template","").replace("{size}","96");if(av.startsWith("//"))av="https:"+av;else if(av.startsWith("/"))av=FORUM+av;if(av.startsWith("https://"))x.put("avatar",av);}}x.put("url",FORUM+"/t/"+t.optLong("id"));out.put(x);}
  return out;
 }
 static String plain(String html){return android.text.Html.fromHtml(html,android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim();}
 static String attr(String tag,String name){java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?:^|\\s)"+java.util.regex.Pattern.quote(name)+"\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(tag);if(!m.find())return "";String v=m.group(1)!=null?m.group(1):m.group(2)!=null?m.group(2):m.group(3);return plain(v);}
 static String imageUrl(String raw){try{if(raw.isEmpty()||raw.startsWith("data:")||raw.startsWith("upload:"))return "";URL url=new URL(new URL(FORUM+"/"),raw);if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||(url.getPort()!=-1&&url.getPort()!=443)||url.toString().length()>2048)return "";return url.toString();}catch(Exception e){return "";}}
 static String codeText(String html){
  String raw=html.replaceAll("(?i)<br\\s*/?>","\n").replaceAll("<[^>]+>","");
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("&(?:#[0-9]+|#x[0-9a-fA-F]+|[a-zA-Z]+);").matcher(raw);
  StringBuffer result=new StringBuffer();while(m.find()){String decoded=android.text.Html.fromHtml(m.group(),android.text.Html.FROM_HTML_MODE_LEGACY).toString();m.appendReplacement(result,java.util.regex.Matcher.quoteReplacement(decoded));}m.appendTail(result);return result.toString();
 }

 // Keep media sources rather than Android Html.fromHtml object replacement characters.
 private static final java.util.regex.Pattern STORY_MEDIA=java.util.regex.Pattern.compile("<video\\b[^>]*>.*?</video\\s*>|<img\\b[^>]*>|<a\\b[^>]*href\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+)[^>]*>.*?</a\\s*>",java.util.regex.Pattern.CASE_INSENSITIVE|java.util.regex.Pattern.DOTALL);
 static boolean videoUrl(String url){try{return new URL(url).getPath().toLowerCase(java.util.Locale.ROOT).matches(".*\\.(mp4|webm|m4v|mov)$");}catch(Exception e){return false;}}
 static String firstTag(String html,String name){java.util.regex.Matcher m=java.util.regex.Pattern.compile("<"+name+"\\b[^>]*>",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(html);return m.find()?m.group():"";}
 static String storyPlain(String html){
  String cleaned=html.replaceAll("(?is)<(?:span|div)\\b[^>]*class\\s*=\\s*['\"][^'\"]*\\b(?:filename|informations|image-size|image-filename|lightbox-meta)\\b[^'\"]*['\"][^>]*>[^<]*</(?:span|div)\\s*>","").replaceAll("(?is)<(?:video|audio)\\b[^>]*>.*?</(?:video|audio)\\s*>","").replaceAll("(?is)<img\\b[^>]*>","");
  return plain(cleaned).replace("\uFFFC","").trim();
 }
 static JSONObject storyMedia(String html)throws JSONException{
  String video=firstTag(html,"video"),img=firstTag(html,"img"),anchor=firstTag(html,"a");
  if(!video.isEmpty()){
   String src=imageUrl(attr(video,"src"));if(src.isEmpty())src=imageUrl(attr(video,"data-src"));if(src.isEmpty()){String source=firstTag(html,"source");src=imageUrl(attr(source,"src"));if(src.isEmpty())src=imageUrl(attr(source,"data-src"));}
   if(src.isEmpty())return null;JSONObject b=new JSONObject().put("type","video").put("url",src);String poster=imageUrl(attr(video,"poster"));if(!poster.isEmpty())b.put("poster",poster);return b;
  }
  String href=imageUrl(attr(anchor,"href"));
  if(!href.isEmpty()&&videoUrl(href)){JSONObject b=new JSONObject().put("type","video").put("url",href);if(!img.isEmpty()){String poster=imageUrl(attr(img,"src"));if(!poster.isEmpty())b.put("poster",poster);}return b;}
  if(img.isEmpty())return null;
  String clazz=attr(img,"class");if(clazz.contains("emoji")||clazz.contains("avatar"))return null;
  String src=imageUrl(attr(img,"data-orig-src"));if(src.isEmpty())src=imageUrl(attr(img,"data-src"));if(src.isEmpty())src=imageUrl(attr(img,"src"));
  if(!href.isEmpty()&&attr(anchor,"class").contains("lightbox")&&!videoUrl(href)&&href.matches("(?i).*\\.(png|jpe?g|gif|webp|avif)(?:\\?.*)?$")){if(!src.isEmpty()&&!href.equals(src))return new JSONObject().put("type","image").put("url",href).put("fallback",src);src=href;}
  return src.isEmpty()?null:new JSONObject().put("type","image").put("url",src);
 }
 static void storyInline(String html,JSONArray out,java.util.Set<String> seen,int[] count)throws JSONException{
  java.util.regex.Matcher m=STORY_MEDIA.matcher(html);int pos=0;
  while(m.find()&&out.length()<100&&count[0]<60){
   JSONObject media=storyMedia(m.group());if(media==null)continue;
   String prose=storyPlain(html.substring(pos,m.start()));if(!prose.isEmpty())out.put(new JSONObject().put("type","text").put("text",prose));
   if(seen.add(media.optString("url"))){out.put(media);count[0]++;}pos=m.end();
  }
  String tail=storyPlain(html.substring(pos));if(!tail.isEmpty())out.put(new JSONObject().put("type","text").put("text",tail));
 }
 static JSONArray storyCellMedia(String html,int[] count)throws JSONException{
  JSONArray out=new JSONArray();java.util.regex.Matcher m=STORY_MEDIA.matcher(html);java.util.HashSet<String> seen=new java.util.HashSet<>();
  while(m.find()&&count[0]<60){JSONObject media=storyMedia(m.group());if(media!=null&&seen.add(media.optString("url"))){out.put(media);count[0]++;}}
  return out;
 }
 static JSONArray storyBlocks(String html)throws JSONException{
  JSONArray out=new JSONArray();java.util.HashSet<String> mediaSeen=new java.util.HashSet<>();int[] mediaCount={0};
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("<(pre|table|h[1-6])\\b[^>]*>(.*?)</\\1\\s*>",java.util.regex.Pattern.CASE_INSENSITIVE|java.util.regex.Pattern.DOTALL).matcher(html);
  int pos=0;
  while(m.find()&&out.length()<100){
   storyInline(html.substring(pos,m.start()),out,mediaSeen,mediaCount);
   String kind=m.group(1).toLowerCase(java.util.Locale.ROOT),body=m.group(2);
   if(kind.equals("pre")){
    String code=codeText(body);if(!code.trim().isEmpty())out.put(new JSONObject().put("type",code.length()<=12000?"code":"omitted").put("text",code.length()<=12000?code:""));
   }else if(kind.equals("table")){
    JSONArray rows=new JSONArray();java.util.regex.Matcher row=java.util.regex.Pattern.compile("<tr\\b[^>]*>(.*?)</tr\\s*>",java.util.regex.Pattern.CASE_INSENSITIVE|java.util.regex.Pattern.DOTALL).matcher(body);
    boolean oversized=false;
    while(row.find()){
     if(rows.length()>=40){oversized=true;break;}
     JSONArray cells=new JSONArray();java.util.regex.Matcher cell=java.util.regex.Pattern.compile("<(th|td)\\b[^>]*>(.*?)</\\1\\s*>",java.util.regex.Pattern.CASE_INSENSITIVE|java.util.regex.Pattern.DOTALL).matcher(row.group(1));
     while(cell.find()){String value=storyPlain(cell.group(2));if(cells.length()>=10||value.length()>1500){oversized=true;break;}JSONArray media=storyCellMedia(cell.group(2),mediaCount);cells.put(new JSONObject().put("text",value).put("header",cell.group(1).equalsIgnoreCase("th")).put("media",media));}
     if(oversized)break;if(cells.length()>0)rows.put(cells);
    }
    if(oversized)out.put(new JSONObject().put("type","omitted"));else if(rows.length()>0)out.put(new JSONObject().put("type","table").put("rows",rows));
   }else {String title=plain(body);if(!title.isEmpty())out.put(new JSONObject().put("type","heading").put("text",title));}
   pos=m.end();
  }
  storyInline(html.substring(pos),out,mediaSeen,mediaCount);
  return out;
 }
 static JSONObject detail(long id)throws Exception{
  JSONObject first=get(FORUM+"/t/"+id+".json").getJSONObject("post_stream").getJSONArray("posts").getJSONObject(0);
  String html=first.optString("cooked");JSONObject out=new JSONObject();out.put("text",plain(html));
  JSONArray blocks=new JSONArray();java.util.HashSet<String> seen=new java.util.HashSet<>();
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("<img\\b[^>]*>",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(html);
  int pos=0,images=0;
  while(m.find()&&images<24){
   String tag=m.group(),clazz=attr(tag,"class");
   if(clazz.contains("emoji")||clazz.contains("avatar"))continue;
   String src=imageUrl(attr(tag,"data-orig-src"));if(src.isEmpty())src=imageUrl(attr(tag,"data-src"));if(src.isEmpty())src=imageUrl(attr(tag,"src"));
   if(src.isEmpty()||!seen.add(src))continue;
   String text=plain(html.substring(pos,m.start()));if(!text.isEmpty())blocks.put(new JSONObject().put("type","text").put("text",text));
   blocks.put(new JSONObject().put("type","image").put("url",src).put("alt",attr(tag,"alt")));pos=m.end();images++;
  }
  String tail=plain(html.substring(pos));if(!tail.isEmpty())blocks.put(new JSONObject().put("type","text").put("text",tail));
  out.put("blocks",blocks);out.put("story_blocks",storyBlocks(html));out.put("author",first.optString("username"));return out;
 }
}
