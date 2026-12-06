package com.devhub.mobile;
import org.json.*;
import java.io.IOException;
final class RobloxApi {
 static String id(String id)throws Exception{if(id==null||!id.matches("[0-9]{1,20}"))throw new IOException("Invalid Roblox ID");return id;}
 static JSONArray groups(String user)throws Exception{
  user=id(user);JSONObject response;
  try{response=Network.get("https://groups.roblox.com/v2/users/"+user+"/groups/roles");}
  catch(Exception e){response=Network.get("https://groups.roblox.com/v1/users/"+user+"/groups/roles");}
  JSONArray rows=response.getJSONArray("data"),out=new JSONArray();
  for(int i=0;i<rows.length()&&i<200;i++){JSONObject row=rows.getJSONObject(i),g=row.optJSONObject("group"),r=row.optJSONObject("role");if(r==null&&row.optJSONArray("roles")!=null){JSONArray roles=row.getJSONArray("roles");for(int k=0;k<roles.length();k++){JSONObject candidate=roles.optJSONObject(k);if(candidate!=null&&(r==null||candidate.optInt("rank",0)>r.optInt("rank",0)))r=candidate;}}if(g==null)continue;if(r==null)r=new JSONObject();JSONObject owner=g.optJSONObject("owner");boolean owns=r.optInt("rank",0)==255||(owner!=null&&user.equals(owner.optString("userId")));out.put(new JSONObject().put("id",g.optString("id")).put("name",g.optString("name")).put("members",g.optLong("memberCount",-1)).put("role",r.optString("name")).put("owned",owns));}
  return out;
 }
 static JSONArray games(String kind,String id)throws Exception{
  id=id(id);JSONObject result;
  if("user".equals(kind))result=Network.get("https://games.roblox.com/v2/users/"+id+"/games?accessFilter=Public&limit=50&sortOrder=Desc");
  else if("group".equals(kind)){try{result=Network.get("https://games.roblox.com/v2/groups/"+id+"/gamesV2?accessFilter=Public&limit=50&sortOrder=Desc");}catch(Exception e){result=Network.get("https://games.roblox.com/v2/groups/"+id+"/games?accessFilter=Public&limit=50&sortOrder=Desc");}}
  else throw new IOException("Invalid owner type");
  JSONArray raw=result.getJSONArray("data"),out=new JSONArray();
  for(int i=0;i<raw.length()&&i<50;i++){JSONObject g=raw.getJSONObject(i);JSONObject place=g.optJSONObject("rootPlace");String universe=g.optString("id",g.optString("universeId",""));if(!universe.matches("[0-9]{1,20}"))continue;out.put(new JSONObject().put("id",universe).put("name",g.optString("name","Experience")).put("placeId",place==null?g.optString("rootPlaceId",""):place.optString("id")).put("visits",g.optLong("placeVisits",-1)));}
  return out;
 }
 static JSONObject game(String universe)throws Exception{
  universe=id(universe);JSONArray arr=Network.get("https://games.roblox.com/v1/games?universeIds="+universe).getJSONArray("data");if(arr.length()==0)throw new IOException("Experience unavailable");
  JSONObject g=arr.getJSONObject(0),out=new JSONObject().put("id",universe).put("name",g.optString("name","Experience")).put("placeId",g.optString("rootPlaceId")).put("description",g.optString("description")).put("playing",g.optLong("playing",-1)).put("visits",g.optLong("visits",-1)).put("favorites",g.optLong("favoritedCount",-1)).put("updated",g.optString("updated"));
  try{JSONArray imgs=Network.get("https://thumbnails.roblox.com/v1/games/icons?universeIds="+universe+"&size=150x150&format=Png&isCircular=false").getJSONArray("data");if(imgs.length()>0)out.put("image",imgs.getJSONObject(0).optString("imageUrl"));}catch(Exception ignored){}
  return out;
 }
 static JSONObject place(String place)throws Exception{JSONObject x=Network.get("https://apis.roblox.com/universes/v1/places/"+id(place)+"/universe");return game(x.getString("universeId"));}
}
