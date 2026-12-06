package com.devhub.mobile;
import java.net.*;import java.io.*;import java.nio.charset.StandardCharsets;
import org.json.*;
final class Network {
 static final String FORUM="https://devforum.roblox.com";
 static String endpoint(String kind){if("news".equals(kind))return FORUM+"/c/updates/announcements/36/l/latest.json";return FORUM+"/c/collaboration/"+(kind.equals("jobs")?"recruitment/82":"portfolios/83")+"/l/latest.json";}
 static JSONObject get(String address) throws Exception {
  HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection(); c.setConnectTimeout(12000);c.setReadTimeout(12000);c.setRequestProperty("Accept","application/json");c.setRequestProperty("User-Agent","DevHub/1.0 (Android; public feed reader)");
  try {if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());try(InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>4000000)throw new IOException("Response too large");out.write(b,0,n);}return new JSONObject(out.toString("UTF-8"));}}finally{c.disconnect();}
 }
 static JSONArray topics(String kind)throws Exception{
  JSONObject root=get(endpoint(kind));JSONArray list=root.getJSONObject("topic_list").getJSONArray("topics"),out=new JSONArray();JSONObject users=new JSONObject();JSONArray u=root.optJSONArray("users");if(u!=null)for(int i=0;i<u.length();i++){JSONObject p=u.getJSONObject(i);users.put(p.optString("id"),p);}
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
 static JSONArray storyBlocks(String html)throws JSONException{
  JSONArray out=new JSONArray();
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("<(pre|table|h[1-6])\\b[^>]*>(.*?)</\\1\\s*>",java.util.regex.Pattern.CASE_INSENSITIVE|java.util.regex.Pattern.DOTALL).matcher(html);
  int pos=0;
  while(m.find()&&out.length()<100){
   String prose=plain(html.substring(pos,m.start()));if(!prose.isEmpty())out.put(new JSONObject().put("type","text").put("text",prose));
   String kind=m.group(1).toLowerCase(java.util.Locale.ROOT),body=m.group(2);
   if(kind.equals("pre")){
    String code=codeText(body);if(!code.trim().isEmpty())out.put(new JSONObject().put("type",code.length()<=12000?"code":"omitted").put("text",code.length()<=12000?code:""));
   }else if(kind.equals("table")){
    JSONArray rows=new JSONArray();java.util.regex.Matcher row=java.util.regex.Pattern.compile("<tr\\b[^>]*>(.*?)</tr\\s*>",java.util.regex.Pattern.CASE_INSENSITIVE|java.util.regex.Pattern.DOTALL).matcher(body);
    boolean oversized=false;
    while(row.find()){
     if(rows.length()>=40){oversized=true;break;}
     JSONArray cells=new JSONArray();java.util.regex.Matcher cell=java.util.regex.Pattern.compile("<(th|td)\\b[^>]*>(.*?)</\\1\\s*>",java.util.regex.Pattern.CASE_INSENSITIVE|java.util.regex.Pattern.DOTALL).matcher(row.group(1));
     while(cell.find()){String value=plain(cell.group(2));if(cells.length()>=10||value.length()>1500){oversized=true;break;}cells.put(new JSONObject().put("text",value).put("header",cell.group(1).equalsIgnoreCase("th")));}
     if(oversized)break;if(cells.length()>0)rows.put(cells);
    }
    if(oversized)out.put(new JSONObject().put("type","omitted"));else if(rows.length()>0)out.put(new JSONObject().put("type","table").put("rows",rows));
   }else {String title=plain(body);if(!title.isEmpty())out.put(new JSONObject().put("type","heading").put("text",title));}
   pos=m.end();
  }
  String tail=plain(html.substring(pos));if(!tail.isEmpty())out.put(new JSONObject().put("type","text").put("text",tail));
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
