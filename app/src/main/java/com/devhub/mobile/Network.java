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
 static JSONObject detail(long id)throws Exception{JSONObject first=get(FORUM+"/t/"+id+".json").getJSONObject("post_stream").getJSONArray("posts").getJSONObject(0);JSONObject out=new JSONObject();out.put("text",android.text.Html.fromHtml(first.optString("cooked")).toString());return out;}
}
