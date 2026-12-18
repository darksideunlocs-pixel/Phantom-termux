package com.termux.app.phantom;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;
import java.net.URL;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** User-managed HTTPS search adapters. Custom feeds use a documented JSON or RSS result shape. */
public final class PhantomSearchProviderManager {
    private static final String PREFS = "phantom_custom_search_providers";
    private static final String HEALTH = "phantom_custom_search_health";
    private static final int MAX_CUSTOM_PROVIDERS = 12;
    private PhantomSearchProviderManager() {}

    public static final class Provider {
        public final String name;
        public final String template;
        public final String format;
        public final boolean enabled;
        Provider(String n, String t, String f, boolean e) { name=n; template=t; format=f; enabled=e; }
    }

    public static synchronized List<Provider> list(Context context) {
        List<Provider> out = new ArrayList<>();
        try {
            JSONArray rows = new JSONArray(context.getSharedPreferences(PREFS,0).getString("items","[]"));
            for (int i=0;i<rows.length();i++) {
                JSONObject r=rows.getJSONObject(i);
                out.add(new Provider(r.optString("name"),r.optString("template"),r.optString("format","json"),r.optBoolean("enabled",true)));
            }
        } catch(Exception ignored) {}
        return out;
    }

    public static synchronized void add(Context context, String name, String template, String format) {
        String n=name==null?"":name.trim();
        String t=template==null?"":template.trim();
        String f=format==null?"json":format.trim().toLowerCase(java.util.Locale.ROOT);
        if(n.length()<2 || n.length()>40) throw new IllegalArgumentException("Provider name must be 2–40 characters.");
        if(!("json".equals(f)||"rss".equals(f))) throw new IllegalArgumentException("Format must be json or rss.");
        if(!validTemplate(t)) throw new IllegalArgumentException("Use a public HTTPS URL containing {query}; local/private hosts and credentials are blocked.");
        JSONArray rows=read(context);
        if (rows.length() >= MAX_CUSTOM_PROVIDERS)
            throw new IllegalArgumentException("You can configure up to " + MAX_CUSTOM_PROVIDERS + " custom providers.");
        for(int i=0;i<rows.length();i++) {
            if(n.equalsIgnoreCase(rows.optJSONObject(i).optString("name"))) throw new IllegalArgumentException("A provider with that name already exists.");
        }
        JSONObject item=new JSONObject();
        try { item.put("name",n); item.put("template",t); item.put("format",f); item.put("enabled",true); rows.put(item); }
        catch(Exception e) { throw new IllegalArgumentException("Could not save provider settings."); }
        save(context,rows);
    }

    /** Replace a provider's name, HTTPS endpoint template, and response format atomically. */
    public static synchronized void edit(Context context, String originalName, String name, String template, String format) {
        String oldName=originalName==null?"":originalName.trim();
        String n=name==null?"":name.trim();
        String t=template==null?"":template.trim();
        String f=format==null?"json":format.trim().toLowerCase(java.util.Locale.ROOT);
        if(n.length()<2 || n.length()>40) throw new IllegalArgumentException("Provider name must be 2–40 characters.");
        if(!("json".equals(f)||"rss".equals(f))) throw new IllegalArgumentException("Format must be json or rss.");
        if(!validTemplate(t)) throw new IllegalArgumentException("Use a public HTTPS URL containing {query}; local/private hosts and credentials are blocked.");
        JSONArray rows=read(context);
        int target=-1;
        for(int i=0;i<rows.length();i++) {
            JSONObject item=rows.optJSONObject(i);
            if(item==null) continue;
            String current=item.optString("name","");
            if(current.equals(oldName)) target=i;
            else if(n.equalsIgnoreCase(current)) throw new IllegalArgumentException("A provider with that name already exists.");
        }
        if(target<0) throw new IllegalArgumentException("The provider no longer exists. Reopen the provider manager and try again.");
        JSONObject replacement=new JSONObject();
        try {
            JSONObject previous=rows.getJSONObject(target);
            replacement.put("name",n);
            replacement.put("template",t);
            replacement.put("format",f);
            replacement.put("enabled",previous.optBoolean("enabled",true));
            rows.put(target,replacement);
        } catch(Exception e) { throw new IllegalArgumentException("Could not update provider settings."); }
        save(context,rows);
        if(!oldName.equals(n)) {
            SharedPreferences health=context.getSharedPreferences(HEALTH,0);
            health.edit().remove(oldName+".failures").remove(oldName+".last_ok").remove(oldName+".failed_at").apply();
        }
    }

    public static synchronized void setEnabled(Context context, String name, boolean enabled) {
        JSONArray rows=read(context);
        for(int i=0;i<rows.length();i++) {
            JSONObject item=rows.optJSONObject(i);
            if(item!=null && name.equals(item.optString("name"))) {
                item.remove("enabled");
                try { item.put("enabled",enabled); } catch(Exception ignored) {}
            }
        }
        save(context,rows);
    }

    public static synchronized void remove(Context context, String name) {
        JSONArray old=read(context), kept=new JSONArray();
        for(int i=0;i<old.length();i++) {
            JSONObject item=old.optJSONObject(i);
            if(item!=null && !name.equals(item.optString("name"))) kept.put(item);
        }
        save(context,kept);
        context.getSharedPreferences(HEALTH,0).edit().remove(name+".failures").remove(name+".last_ok").remove(name+".failed_at").apply();
    }

    public static String healthReport(Context context) {
        SharedPreferences p=context.getSharedPreferences(HEALTH,0);
        StringBuilder out=new StringBuilder();
        for(Provider provider:list(context)) {
            int failures=p.getInt(provider.name+".failures",0);
            long ok=p.getLong(provider.name+".last_ok",0);
            out.append(provider.name).append(": ").append(!provider.enabled?"disabled":failures>=3 && System.currentTimeMillis()-p.getLong(provider.name+".failed_at",0)<60000?"cooling down":failures==0?"not yet tested":"available / retrying");
            if(ok>0) out.append(" • last success ").append((System.currentTimeMillis()-ok)/1000).append("s ago");
            out.append('\n');
        }
        return out.toString();
    }

    public static String checkProviders(Context context) {
        StringBuilder out=new StringBuilder();
        SharedPreferences health=context.getSharedPreferences(HEALTH,0);
        for(Provider provider:list(context)) {
            if(!provider.enabled) { out.append(provider.name).append(": disabled\n"); continue; }
            try {
                List<PhantomSearchResult> sample=fetch(provider,"phantom health check");
                health.edit().putInt(provider.name+".failures",0).putLong(provider.name+".last_ok",System.currentTimeMillis()).apply();
                out.append(provider.name).append(": OK • ").append(sample.size()).append(" sample results\n");
            } catch(Exception e) {
                health.edit().putInt(provider.name+".failures",health.getInt(provider.name+".failures",0)+1).putLong(provider.name+".failed_at",System.currentTimeMillis()).apply();
                out.append(provider.name).append(": unavailable • ").append(e.getMessage()==null?"request failed":e.getMessage()).append('\n');
            }
        }
        return out.toString();
    }

    public static List<PhantomSearchResult> search(Context context,String query) {
        List<Provider> providers=list(context);
        ExecutorService pool=Executors.newFixedThreadPool(Math.max(1,Math.min(4,providers.size())));
        List<Future<List<PhantomSearchResult>>> tasks=new ArrayList<>();
        List<Provider> active=new ArrayList<>();
        SharedPreferences health=context.getSharedPreferences(HEALTH,0);
        for(Provider p:providers) {
            if(!p.enabled) continue;
            long failed=health.getLong(p.name+".failed_at",0);
            if(health.getInt(p.name+".failures",0)>=3 && System.currentTimeMillis()-failed<60000) continue;
            active.add(p);
            tasks.add(pool.submit(() -> fetch(p,query)));
        }
        List<PhantomSearchResult> out=new ArrayList<>();
        for(int i=0;i<tasks.size();i++) {
            Provider p=active.get(i);
            try {
                List<PhantomSearchResult> rows=tasks.get(i).get(8,TimeUnit.SECONDS);
                out.addAll(rows);
                health.edit().putInt(p.name+".failures",0).putLong(p.name+".last_ok",System.currentTimeMillis()).apply();
            } catch(Exception e) {
                tasks.get(i).cancel(true);
                health.edit().putInt(p.name+".failures",health.getInt(p.name+".failures",0)+1).putLong(p.name+".failed_at",System.currentTimeMillis()).apply();
            }
        }
        pool.shutdownNow();
        return out;
    }

    private static List<PhantomSearchResult> fetch(Provider p,String query) throws Exception {
        String endpoint=p.template.replace("{query}",java.net.URLEncoder.encode(query,"UTF-8"));
        Uri parsed=Uri.parse(endpoint);
        java.net.InetAddress[] addresses=java.net.InetAddress.getAllByName(parsed.getHost());
        for(java.net.InetAddress address:addresses) {
            if(address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress() || address.isMulticastAddress())
                throw new java.io.IOException("Provider host resolves to a private or local address.");
        }
        HttpURLConnection c=(HttpURLConnection)new URL(endpoint).openConnection();
        c.setConnectTimeout(6000); c.setReadTimeout(6000); c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent","PhantomSearch/0.2 (custom-provider)");
        c.setRequestProperty("Accept","rss".equals(p.format)?"application/rss+xml,application/xml":"application/json");
        String body;
        try {
            int code=c.getResponseCode();
            if(code<200 || code>=300) throw new java.io.IOException("HTTP "+code);
            java.io.InputStream in=c.getInputStream();
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            byte[] buffer=new byte[4096]; int n;
            while((n=in.read(buffer))!=-1 && out.size()<1000000) out.write(buffer,0,n);
            in.close(); body=out.toString("UTF-8");
        } finally { c.disconnect(); }
        List<PhantomSearchResult> results=new ArrayList<>();
        if("rss".equals(p.format)) {
            XmlPullParser parser=XmlPullParserFactory.newInstance().newPullParser();
            parser.setInput(new java.io.StringReader(body));
            String title="",link="",description=""; int event;
            while((event=parser.next())!=XmlPullParser.END_DOCUMENT && results.size()<15) {
                if(event==XmlPullParser.START_TAG) {
                    String tag=parser.getName();
                    if("item".equalsIgnoreCase(tag) || "entry".equalsIgnoreCase(tag)) { title="";link="";description=""; }
                    else if("title".equalsIgnoreCase(tag)) title=parser.nextText();
                    else if("link".equalsIgnoreCase(tag)) {
                        String candidate=parser.getAttributeValue(null,"href");
                        link=(candidate==null || candidate.isEmpty())?parser.nextText():candidate;
                    } else if("description".equalsIgnoreCase(tag) || "summary".equalsIgnoreCase(tag) || "content".equalsIgnoreCase(tag)) description=parser.nextText();
                } else if(event==XmlPullParser.END_TAG && ("item".equalsIgnoreCase(parser.getName()) || "entry".equalsIgnoreCase(parser.getName()))) {
                    if(PhantomSearchEngine.isHttp(link)) results.add(new PhantomSearchResult(title,link,PhantomSearchEngine.clean(description),p.name));
                }
            }
        } else {
            JSONArray rows=null;
            if(body.trim().startsWith("[")) rows=new JSONArray(body);
            else {
                JSONObject root=new JSONObject(body);
                rows=root.optJSONArray("results");
                if(rows==null) rows=root.optJSONArray("items");
            }
            if(rows!=null) for(int i=0;i<rows.length() && i<15;i++) {
                JSONObject row=rows.optJSONObject(i); if(row==null) continue;
                String title=row.optString("title",row.optString("name",""));
                String link=row.optString("url",row.optString("link",""));
                String snippet=row.optString("snippet",row.optString("description",""));
                if(PhantomSearchEngine.isHttp(link)) results.add(new PhantomSearchResult(title,link,PhantomSearchEngine.clean(snippet),p.name));
            }
        }
        return results;
    }

    private static boolean validTemplate(String template) {
        if(template.length()>1500 || !template.contains("{query}") || !template.startsWith("https://")) return false;
        try {
            Uri uri=Uri.parse(template.replace("{query}","phantomtest"));
            String host=uri.getHost();
            String authority=uri.getEncodedAuthority();
            if(host==null || host.isEmpty() || authority==null || authority.contains("@") || uri.getPort()!=-1 && uri.getPort()!=443) return false;
            String h=host.toLowerCase(java.util.Locale.ROOT);
            if(h.equals("localhost") || h.endsWith(".localhost") || h.endsWith(".local") || h.equals("::1") || h.startsWith("10.") || h.startsWith("127.") || h.startsWith("192.168.") || h.startsWith("169.254.") || h.matches("172\\.(1[6-9]|2[0-9]|3[01])\\..*")) return false;
            return true;
        } catch(Exception e) { return false; }
    }
    private static JSONArray read(Context c) {
        try { return new JSONArray(c.getSharedPreferences(PREFS,0).getString("items","[]")); }
        catch(Exception e) { return new JSONArray(); }
    }
    private static void save(Context c,JSONArray rows) {
        c.getSharedPreferences(PREFS,0).edit().putString("items",rows.toString()).apply();
    }
}
