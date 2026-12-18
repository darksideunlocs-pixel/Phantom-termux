package com.termux.app.phantom;

import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Multi-provider search using public endpoints; no API key is embedded. */
public final class PhantomSearchEngine {
    private static final int TIMEOUT_MS = 9000;
    private PhantomSearchEngine() {}

    public static List<PhantomSearchResult> search(String query) {
        Map<String, PhantomSearchResult> merged = new LinkedHashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            List<Future<List<PhantomSearchResult>>> tasks = new ArrayList<>();
            tasks.add(pool.submit(() -> duckDuckGo(query)));
            tasks.add(pool.submit(() -> wikipedia(query)));
            tasks.add(pool.submit(() -> bingRss(query)));
            for (Future<List<PhantomSearchResult>> task : tasks) {
                try {
                    for (PhantomSearchResult item : task.get(11, TimeUnit.SECONDS))
                        if (isHttp(item.url)) merged.putIfAbsent(item.url, item);
                } catch (Exception ignored) { task.cancel(true); }
            }
        } finally { pool.shutdownNow(); }
        return new ArrayList<>(merged.values());
    }

    private static List<PhantomSearchResult> duckDuckGo(String query) throws Exception {
        String html = get("https://html.duckduckgo.com/html/?q=" + enc(query), "text/html");
        List<PhantomSearchResult> out = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            "(?is)<a[^>]+class=[\"'][^\"']*result__a[^\"']*[\"'][^>]+href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>")
            .matcher(html);
        while (m.find() && out.size() < 12) {
            String url = decodeRedirect(stripTags(m.group(1)));
            String title = clean(stripTags(m.group(2)));
            if (isHttp(url)) out.add(new PhantomSearchResult(title, url, "", "DuckDuckGo"));
        }
        return out;
    }

    private static List<PhantomSearchResult> wikipedia(String query) throws Exception {
        String endpoint = "https://en.wikipedia.org/w/api.php?action=query&list=search&format=json&srsearch=" + enc(query);
        JSONObject root = new JSONObject(get(endpoint, "application/json"));
        JSONArray rows = root.getJSONObject("query").getJSONArray("search");
        List<PhantomSearchResult> out = new ArrayList<>();
        for (int i = 0; i < rows.length() && i < 8; i++) {
            JSONObject row = rows.getJSONObject(i);
            String title = row.optString("title", "");
            String url = "https://en.wikipedia.org/wiki/" + Uri.encode(title).replace("%20", "_");
            out.add(new PhantomSearchResult(title, url, clean(row.optString("snippet", "")), "Wikipedia"));
        }
        return out;
    }

    private static List<PhantomSearchResult> bingRss(String query) throws Exception {
        String xml = get("https://www.bing.com/search?format=rss&q=" + enc(query), "application/rss+xml");
        XmlPullParser parser = XmlPullParserFactory.newInstance().newPullParser();
        parser.setInput(new java.io.StringReader(xml));
        List<PhantomSearchResult> out = new ArrayList<>();
        String title = "", link = "", description = "";
        int event;
        while ((event = parser.next()) != XmlPullParser.END_DOCUMENT && out.size() < 12) {
            if (event == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if ("item".equalsIgnoreCase(tag)) { title = ""; link = ""; description = ""; }
                else if ("title".equalsIgnoreCase(tag)) title = parser.nextText();
                else if ("link".equalsIgnoreCase(tag)) link = parser.nextText();
                else if ("description".equalsIgnoreCase(tag)) description = parser.nextText();
            } else if (event == XmlPullParser.END_TAG && "item".equalsIgnoreCase(parser.getName()) && isHttp(link)) {
                out.add(new PhantomSearchResult(clean(title), link, clean(stripTags(description)), "Bing RSS"));
            }
        }
        return out;
    }

    static String get(String address, String accept) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "PhantomSearch/0.2 (Android; public-web-search)");
        connection.setRequestProperty("Accept", accept);
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) throw new java.io.IOException("HTTP " + code);
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1 && output.size() < 2_000_000) output.write(buffer, 0, count);
                return new String(output.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally { connection.disconnect(); }
    }

    static boolean isHttp(String value) {
        return value != null && (value.startsWith("https://") || value.startsWith("http://"));
    }
    static String enc(String value) throws Exception { return URLEncoder.encode(value, "UTF-8"); }
    static String stripTags(String value) { return value == null ? "" : value.replaceAll("(?is)<[^>]+>", " "); }
    static String clean(String value) {
        return value == null ? "" : value.replace("&amp;", "&").replace("&quot;", "\"")
            .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
            .replaceAll("\\s+", " ").trim();
    }
    private static String decodeRedirect(String value) {
        try {
            Uri uri = Uri.parse(value);
            String target = uri.getQueryParameter("uddg");
            return target == null ? value : target;
        } catch (Exception ignored) { return value; }
    }
}
