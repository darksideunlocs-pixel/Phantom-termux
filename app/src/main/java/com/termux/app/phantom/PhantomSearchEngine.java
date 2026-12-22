package com.termux.app.phantom;

import android.content.Context;
import android.content.SharedPreferences;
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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Parallel public search adapters with persistent health/circuit-breaker state. */
public final class PhantomSearchEngine {
    private static final int TIMEOUT_MS = 15000;
    private static long lastGdeltRequestAt = 0L;
    private static final long COOLDOWN_MS = 60_000L;
    private static final String PREFS = "phantom_search_provider_health";
    private static final String[] PROVIDERS = {
        "DuckDuckGo", "Bing RSS", "Google News RSS", "GDELT", "Wikipedia", "OpenAlex", "Crossref", "Internet Archive", "arXiv", "PubMed"
    };
    private PhantomSearchEngine() {}

    public static List<PhantomSearchResult> search(Context context, String query) {
        final SharedPreferences health = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ExecutorService pool = Executors.newFixedThreadPool(PROVIDERS.length);
        Map<String, Future<List<PhantomSearchResult>>> jobs = new LinkedHashMap<>();
        for (String provider : PROVIDERS) {
            if (isCoolingDown(health, provider)) continue;
            jobs.put(provider, pool.submit(providerTask(provider, query)));
        }
        Map<String, PhantomSearchResult> unique = new LinkedHashMap<>();
        for (Map.Entry<String, Future<List<PhantomSearchResult>>> entry : jobs.entrySet()) {
            String provider = entry.getKey();
            try {
                List<PhantomSearchResult> rows = entry.getValue().get(10, TimeUnit.SECONDS);
                if (rows == null) throw new IllegalStateException("empty provider response");
                markHealthy(health, provider);
                for (PhantomSearchResult row : rows) {
                    if (!isHttp(row.url)) continue;
                    String key = canonicalUrl(row.url);
                    PhantomSearchResult previous = unique.get(key);
                    if (previous == null || relevanceScore(row, query) > relevanceScore(previous, query)) unique.put(key, row);
                }
            } catch (Exception error) {
                entry.getValue().cancel(true);
                markFailed(health, provider);
            }
        }
        for (PhantomSearchResult row : PhantomSearchProviderManager.search(context, query)) {
            if (!isHttp(row.url)) continue;
            String key = canonicalUrl(row.url);
            PhantomSearchResult previous = unique.get(key);
            if (previous == null || relevanceScore(row, query) > relevanceScore(previous, query)) unique.put(key, row);
        }
        pool.shutdownNow();
        List<PhantomSearchResult> results = new ArrayList<>(unique.values());
        results.sort((a, b) -> {
            int byRelevance = Integer.compare(relevanceScore(b, query), relevanceScore(a, query));
            if (byRelevance != 0) return byRelevance;
            int byProvider = a.provider.compareToIgnoreCase(b.provider);
            return byProvider != 0 ? byProvider : a.title.compareToIgnoreCase(b.title);
        });
        return results;
    }

    public static String healthReport(Context context) {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        StringBuilder report = new StringBuilder();
        for (String name : PROVIDERS) {
            int failures = p.getInt(name + ".failures", 0);
            long lastOk = p.getLong(name + ".last_ok", 0L);
            boolean cooling = isCoolingDown(p, name);
            report.append(name).append(": ");
            report.append(cooling ? "cooling down" : failures == 0 ? "not yet tested" : "available / retrying");
            if (lastOk > 0) report.append(" • last success ").append((System.currentTimeMillis()-lastOk)/1000).append("s ago");
            if (failures > 0) report.append(" • failures ").append(failures);
            report.append('\n');
        }
        return report.toString();
    }

    /** Exercise each real endpoint/parser concurrently with a hard per-provider deadline. */
    public static String checkProviders(Context context) {
        SharedPreferences health = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        // Keep public-provider diagnostics sequential to avoid burst traffic and shared-IP rate limits.
        ExecutorService checks = Executors.newSingleThreadExecutor();
        Map<String, Future<List<PhantomSearchResult>>> jobs = new LinkedHashMap<>();
        for (String provider : PROVIDERS) jobs.put(provider, checks.submit(providerTask(provider, "Android")));
        Map<String, String> reports = new LinkedHashMap<>();
        try {
            for (String provider : PROVIDERS) {
                Future<List<PhantomSearchResult>> job = jobs.get(provider);
                try {
                    List<PhantomSearchResult> sample = job.get(90, TimeUnit.SECONDS);
                    if (sample == null || sample.isEmpty()) throw new java.io.IOException("provider returned zero parsed results");
                    markHealthy(health, provider);
                    reports.put(provider, provider + ": OK • " + sample.size() + " parsed results");
                } catch (Exception e) {
                    job.cancel(true);
                    markFailed(health, provider);
                    Throwable cause = e instanceof java.util.concurrent.ExecutionException && e.getCause() != null ? e.getCause() : e;
                    String reason = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
                    reports.put(provider, provider + ": unavailable • " + reason);
                }
            }
        } finally {
            checks.shutdownNow();
        }
        StringBuilder out = new StringBuilder();
        for (String provider : PROVIDERS) out.append(reports.get(provider)).append(System.lineSeparator());
        return out.toString();
    }

    private static Callable<List<PhantomSearchResult>> providerTask(String name, String q) {
        return () -> {
            switch (name) {
                case "DuckDuckGo": return duckDuckGo(q);
                case "Bing RSS": return bingRss(q);
                case "Google News RSS": return googleNewsRss(q);
                case "GDELT": return gdelt(q);
                case "arXiv": return arxiv(q);
                case "PubMed": return pubMed(q);
                case "Wikipedia": return wikipedia(q);
                case "OpenAlex": return openAlex(q);
                case "Crossref": return crossref(q);
                case "Internet Archive": return internetArchive(q);
                default: return new ArrayList<>();
            }
        };
    }

    private static boolean isCoolingDown(SharedPreferences p, String name) {
        int failures = p.getInt(name + ".failures", 0);
        long failedAt = p.getLong(name + ".failed_at", 0L);
        return failures >= 3 && System.currentTimeMillis() - failedAt < COOLDOWN_MS;
    }
    private static void markHealthy(SharedPreferences p, String name) {
        p.edit().putInt(name + ".failures", 0).putLong(name + ".last_ok", System.currentTimeMillis()).apply();
    }
    private static void markFailed(SharedPreferences p, String name) {
        p.edit().putInt(name + ".failures", p.getInt(name + ".failures", 0)+1)
            .putLong(name + ".failed_at", System.currentTimeMillis()).apply();
    }

    private static List<PhantomSearchResult> duckDuckGo(String query) throws Exception {
        String html = get("https://html.duckduckgo.com/html/?q=" + enc(query), "text/html");
        List<PhantomSearchResult> out = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            "(?is)<a[^>]+class=[\\\"'][^\\\"']*result__a[^\\\"']*[\\\"'][^>]+href=[\\\"']([^\\\"']+)[\\\"'][^>]*>(.*?)</a>").matcher(html);
        while (m.find() && out.size() < 12) {
            String url = decodeRedirect(stripTags(m.group(1)));
            if (isHttp(url)) out.add(new PhantomSearchResult(clean(stripTags(m.group(2))), url, "", "DuckDuckGo"));
        }
        return out;
    }

    private static List<PhantomSearchResult> wikipedia(String query) throws Exception {
        String endpoint = "https://en.wikipedia.org/w/api.php?action=query&list=search&format=json&srsearch=" + enc(query);
        JSONObject root = new JSONObject(get(endpoint, "application/json"));
        JSONArray rows = root.getJSONObject("query").getJSONArray("search");
        List<PhantomSearchResult> out = new ArrayList<>();
        for (int i=0; i<rows.length() && i<8; i++) {
            JSONObject row = rows.getJSONObject(i);
            String title = row.optString("title", "");
            out.add(new PhantomSearchResult(title, "https://en.wikipedia.org/wiki/" + Uri.encode(title).replace("%20","_"),
                clean(row.optString("snippet","")), "Wikipedia"));
        }
        return out;
    }

    private static List<PhantomSearchResult> bingRss(String query) throws Exception {
        String xml = get("https://www.bing.com/search?format=rss&q=" + enc(query), "application/rss+xml");
        XmlPullParser parser = XmlPullParserFactory.newInstance().newPullParser();
        parser.setInput(new java.io.StringReader(xml));
        List<PhantomSearchResult> out = new ArrayList<>();
        String title="", link="", description="";
        int event;
        while ((event=parser.next()) != XmlPullParser.END_DOCUMENT && out.size()<12) {
            if (event==XmlPullParser.START_TAG) {
                String tag=parser.getName();
                if ("item".equalsIgnoreCase(tag)) { title=""; link=""; description=""; }
                else if ("title".equalsIgnoreCase(tag)) title=parser.nextText();
                else if ("link".equalsIgnoreCase(tag)) link=parser.nextText();
                else if ("description".equalsIgnoreCase(tag)) description=parser.nextText();
            } else if (event==XmlPullParser.END_TAG && "item".equalsIgnoreCase(parser.getName()) && isHttp(link)) {
                out.add(new PhantomSearchResult(clean(title),link,clean(stripTags(description)),"Bing RSS"));
            }
        }
        return out;
    }

    private static List<PhantomSearchResult> openAlex(String query) throws Exception {
        String url="https://api.openalex.org/works?search="+enc(query)+"&per-page=10";
        JSONObject root=new JSONObject(get(url,"application/json"));
        JSONArray rows=root.optJSONArray("results");
        List<PhantomSearchResult> out=new ArrayList<>();
        if(rows!=null) for(int i=0;i<rows.length();i++) {
            JSONObject row=rows.getJSONObject(i);
            String title=row.optString("title","");
            String link=row.optString("doi","");
            if(link.startsWith("https://doi.org/")) { /* already a canonical DOI URL */ }
            else if(!link.isEmpty()) link="https://doi.org/"+link.replace("https://doi.org/","");
            if(link.isEmpty()) link=row.optString("id","");
            if(isHttp(link)) out.add(new PhantomSearchResult(title,link,"Scholarly work • "+row.optString("publication_year",""),"OpenAlex"));
        }
        return out;
    }

    private static List<PhantomSearchResult> crossref(String query) throws Exception {
        JSONObject root=new JSONObject(get("https://api.crossref.org/works?rows=10&query="+enc(query),"application/json"));
        JSONArray rows=root.getJSONObject("message").optJSONArray("items");
        List<PhantomSearchResult> out=new ArrayList<>();
        if(rows!=null) for(int i=0;i<rows.length();i++) {
            JSONObject row=rows.getJSONObject(i);
            JSONArray titles=row.optJSONArray("title");
            String title=titles!=null && titles.length()>0 ? titles.optString(0,"") : "Untitled work";
            String url=row.optString("URL","");
            String author="";
            JSONArray authors=row.optJSONArray("author");
            if(authors!=null && authors.length()>0) author=authors.getJSONObject(0).optString("family","");
            if(isHttp(url)) out.add(new PhantomSearchResult(title,url,author.isEmpty()?"Scholarly publication":"Author: "+author,"Crossref"));
        }
        return out;
    }

    private static List<PhantomSearchResult> internetArchive(String query) throws Exception {
        String endpoint="https://archive.org/advancedsearch.php?q="+enc(query)+"&fl[]=identifier,title,description&rows=10&page=1&output=json";
        JSONObject root=new JSONObject(get(endpoint,"application/json"));
        JSONArray rows=root.getJSONObject("response").optJSONArray("docs");
        List<PhantomSearchResult> out=new ArrayList<>();
        if(rows!=null) for(int i=0;i<rows.length();i++) {
            JSONObject row=rows.getJSONObject(i);
            String id=row.optString("identifier","");
            if(!id.isEmpty()) out.add(new PhantomSearchResult(row.optString("title",id),
                "https://archive.org/details/"+Uri.encode(id),clean(row.optString("description","")),"Internet Archive"));
        }
        return out;
    }


    /** Public Google News RSS search; no key required. */
    private static List<PhantomSearchResult> googleNewsRss(String query) throws Exception {
        String endpoint = "https://news.google.com/rss/search?q=" + enc(query) + "&hl=en-US&gl=US&ceid=US:en";
        return parseRss(get(endpoint, "application/rss+xml"), "Google News RSS", 12);
    }

    private static List<PhantomSearchResult> parseRss(String xml, String provider, int limit) throws Exception {
        XmlPullParser parser = XmlPullParserFactory.newInstance().newPullParser();
        parser.setInput(new java.io.StringReader(xml));
        List<PhantomSearchResult> out = new ArrayList<>();
        String title = "", link = "", description = "";
        int event;
        while ((event = parser.next()) != XmlPullParser.END_DOCUMENT && out.size() < limit) {
            if (event == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if ("item".equalsIgnoreCase(tag)) { title = ""; link = ""; description = ""; }
                else if ("title".equalsIgnoreCase(tag)) title = parser.nextText();
                else if ("link".equalsIgnoreCase(tag)) link = parser.nextText();
                else if ("description".equalsIgnoreCase(tag)) description = parser.nextText();
            } else if (event == XmlPullParser.END_TAG && "item".equalsIgnoreCase(parser.getName()) && isHttp(link)) {
                out.add(new PhantomSearchResult(clean(title), link, clean(stripTags(description)), provider));
            }
        }
        return out;
    }

    /** GDELT DOC 2.1 free global-news search API. */
    private static List<PhantomSearchResult> gdelt(String query) throws Exception {
        // GDELT DOC asks clients to keep requests at least five seconds apart.
        synchronized (PhantomSearchEngine.class) {
            long waitMs = 6000L - (System.currentTimeMillis() - lastGdeltRequestAt);
            if (waitMs > 0) {
                try { Thread.sleep(waitMs); }
                catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new java.io.IOException("interrupted while waiting for GDELT request slot", interrupted);
                }
            }
            lastGdeltRequestAt = System.currentTimeMillis();
        }
        String endpoint = "https://api.gdeltproject.org/api/v2/doc/doc?query=" + enc(query) + "&mode=ArtList&format=json&maxrecords=10&timespan=7d&sort=HybridRel";
        JSONObject root = new JSONObject(get(endpoint, "application/json"));
        JSONArray rows = root.optJSONArray("articles");
        List<PhantomSearchResult> out = new ArrayList<>();
        if (rows != null) for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            String url = row.optString("url", "");
            if (isHttp(url)) {
                String snippet = row.optString("seendate", "");
                String domain = row.optString("domain", "");
                if (!domain.isEmpty()) snippet = snippet.isEmpty() ? domain : snippet + " • " + domain;
                out.add(new PhantomSearchResult(row.optString("title", url), url, snippet, "GDELT"));
            }
        }
        return out;
    }

    /** arXiv Atom API for open scholarly preprints. */
    private static List<PhantomSearchResult> arxiv(String query) throws Exception {
        String endpoint = "https://export.arxiv.org/api/query?search_query=all:" + enc(query) + "&start=0&max_results=12";
        XmlPullParser parser = XmlPullParserFactory.newInstance().newPullParser();
        parser.setInput(new java.io.StringReader(get(endpoint, "application/atom+xml,application/xml")));
        List<PhantomSearchResult> out = new ArrayList<>();
        String title = "", link = "", summary = "";
        int event;
        while ((event = parser.next()) != XmlPullParser.END_DOCUMENT && out.size() < 12) {
            if (event == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if ("entry".equalsIgnoreCase(tag)) { title = ""; link = ""; summary = ""; }
                else if ("title".equalsIgnoreCase(tag)) title = parser.nextText();
                else if ("summary".equalsIgnoreCase(tag)) summary = parser.nextText();
                else if ("id".equalsIgnoreCase(tag)) link = parser.nextText();
            } else if (event == XmlPullParser.END_TAG && "entry".equalsIgnoreCase(parser.getName()) && isHttp(link)) {
                out.add(new PhantomSearchResult(clean(title), link, clean(summary), "arXiv"));
            }
        }
        return out;
    }

    /** PubMed E-utilities search and fetch, using the public NCBI endpoint. */
    private static List<PhantomSearchResult> pubMed(String query) throws Exception {
        String searchUrl = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi?db=pubmed&retmode=json&retmax=10&term=" + enc(query);
        JSONObject search = new JSONObject(get(searchUrl, "application/json"));
        JSONArray ids = search.getJSONObject("esearchresult").optJSONArray("idlist");
        List<PhantomSearchResult> out = new ArrayList<>();
        if (ids == null || ids.length() == 0) return out;
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < ids.length() && i < 10; i++) {
            if (joined.length() > 0) joined.append(',');
            joined.append(ids.optString(i));
        }
        String fetchUrl = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/efetch.fcgi?db=pubmed&retmode=xml&id=" + joined;
        XmlPullParser parser = XmlPullParserFactory.newInstance().newPullParser();
        parser.setInput(new java.io.StringReader(get(fetchUrl, "application/xml")));
        String title = "", abstractText = "", pmid = "";
        boolean inArticle = false;
        int event;
        while ((event = parser.next()) != XmlPullParser.END_DOCUMENT && out.size() < 10) {
            if (event == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if ("PubmedArticle".equalsIgnoreCase(tag)) { title = ""; abstractText = ""; pmid = ""; inArticle = true; }
                else if (inArticle && "ArticleTitle".equalsIgnoreCase(tag)) title = readElementText(parser);
                else if (inArticle && "AbstractText".equalsIgnoreCase(tag)) {
                    String part = readElementText(parser);
                    abstractText = abstractText.isEmpty() ? part : abstractText + " " + part;
                } else if (inArticle && "PMID".equalsIgnoreCase(tag)) pmid = readElementText(parser);
            } else if (event == XmlPullParser.END_TAG && "PubmedArticle".equalsIgnoreCase(parser.getName())) {
                if (!pmid.isEmpty()) out.add(new PhantomSearchResult(clean(title), "https://pubmed.ncbi.nlm.nih.gov/" + pmid + "/", clean(abstractText), "PubMed"));
                inArticle = false;
            }
        }
        return out;
    }

    /** Reads element text while tolerating nested inline markup in PubMed XML. */
    private static String readElementText(XmlPullParser parser) throws Exception {
        StringBuilder text = new StringBuilder();
        int depth = 1;
        while (depth > 0) {
            int event = parser.next();
            if (event == XmlPullParser.START_TAG) {
                depth++;
                text.append(' ');
            } else if (event == XmlPullParser.END_TAG) {
                depth--;
                if (depth > 0) text.append(' ');
            } else if (event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT
                    || event == XmlPullParser.ENTITY_REF) {
                String part = parser.getText();
                if (part != null) text.append(part);
            }
        }
        return text.toString().replaceAll("\\s+", " ").trim();
    }

    static String get(String address,String accept) throws Exception {
        for (int attempt = 0; attempt < 3; attempt++) {
            HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();
            c.setRequestMethod("GET"); c.setConnectTimeout(TIMEOUT_MS); c.setReadTimeout(TIMEOUT_MS);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent","PhantomSearch/0.5 (Android; public-web-search)");
            c.setRequestProperty("Accept",accept);
            try {
                int code=c.getResponseCode();
                if (code == 429 && attempt < 1) {
                    String retryAfter = c.getHeaderField("Retry-After");
                    // GDELT commonly omits Retry-After and may rate-limit shared CI egress.
                    // Keep the retry inside the 90-second provider diagnostic deadline.
                    // A longer server Retry-After is treated as a temporary provider failure
                    // rather than sleeping until the diagnostic cancels the request.
                    long delayMs = 30000L;
                    if (retryAfter != null) {
                        try { delayMs = Math.max(5000L, Math.min(45000L, Long.parseLong(retryAfter.trim()) * 1000L)); }
                        catch (NumberFormatException ignored) { /* use conservative fallback */ }
                    }
                    c.disconnect();
                    try { Thread.sleep(delayMs); }
                    catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new java.io.IOException("interrupted while waiting for HTTP 429 retry", interrupted);
                    }
                    continue;
                }
                if(code<200 || code>=300) throw new java.io.IOException("HTTP "+code);
                try(InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                    byte[] buf=new byte[8192]; int n;
                    while((n=in.read(buf))!=-1 && out.size()<2_000_000) out.write(buf,0,n);
                    return new String(out.toByteArray(),StandardCharsets.UTF_8);
                }
            } finally { c.disconnect(); }
        }
        throw new java.io.IOException("HTTP 429 after retry limit");
    }
    /** Deterministic BM25-inspired ranking: phrase, coverage, title position and context. */
    static int relevanceScore(PhantomSearchResult result, String query) {
        if (result == null) return Integer.MIN_VALUE;
        String title = result.title == null ? "" : result.title.toLowerCase(java.util.Locale.ROOT);
        String snippet = result.snippet == null ? "" : result.snippet.toLowerCase(java.util.Locale.ROOT);
        String normalized = query == null ? "" : query.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        if (normalized.isEmpty()) return title.isEmpty() ? 0 : 3;
        String[] terms = normalized.split("\\s+");
        int score = title.isEmpty() ? 0 : 2;
        if (title.equals(normalized)) score += 32;
        else if (title.startsWith(normalized)) score += 22;
        else if (title.contains(normalized)) score += 16;
        int considered = 0, titleHits = 0, snippetHits = 0;
        for (String term : terms) {
            if (term.length() < 2) continue;
            considered++;
            int titleAt = title.indexOf(term);
            int snippetAt = snippet.indexOf(term);
            if (titleAt >= 0) {
                titleHits++;
                score += titleAt == 0 ? 8 : Math.max(2, 7 - Math.min(5, titleAt / 18));
                if (containsWord(title, term)) score += 2;
            }
            if (snippetAt >= 0) { snippetHits++; score += 2; }
        }
        if (considered > 0) {
            score += (titleHits * 12) / considered;
            score += (snippetHits * 4) / considered;
            if (titleHits == considered) score += 12;
            else if (titleHits + snippetHits == considered) score += 5;
        }
        if (!snippet.isEmpty()) score += Math.min(4, snippet.length() / 120);
        if (title.length() < 4) score -= 5;
        if (title.matches("(?i)^(home|welcome|untitled|search results?)$")) score -= 10;
        return score;
    }

    private static boolean containsWord(String text, String term) {
        return java.util.regex.Pattern.compile("(?<![\\p{L}\\p{N}])"
                + java.util.regex.Pattern.quote(term) + "(?![\\p{L}\\p{N}])")
                .matcher(text).find();
    }

    /** Canonicalizes result URLs and removes common analytics-only query parameters. */
    static String canonicalUrl(String value) {
        if (value == null) return "";
        try {
            java.net.URI uri = new java.net.URI(value.trim()).normalize();
            String scheme = uri.getScheme() == null ? "https" : uri.getScheme().toLowerCase(java.util.Locale.ROOT);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(java.util.Locale.ROOT);
            if (host.isEmpty()) return value.trim();
            int port = uri.getPort();
            if (("https".equals(scheme) && port == 443) || ("http".equals(scheme) && port == 80)) port = -1;
            String path = uri.getRawPath() == null ? "" : uri.getRawPath();
            while (path.length() > 1 && path.endsWith("/")) path = path.substring(0, path.length() - 1);
            List<String> kept = new ArrayList<>();
            String rawQuery = uri.getRawQuery();
            if (rawQuery != null && !rawQuery.isEmpty()) {
                for (String pair : rawQuery.split("&")) {
                    String key = pair.split("=", 2)[0];
                    String decodedKey;
                    try { decodedKey = java.net.URLDecoder.decode(key, "UTF-8").toLowerCase(java.util.Locale.ROOT); }
                    catch (Exception ignored) { decodedKey = key.toLowerCase(java.util.Locale.ROOT); }
                    if (decodedKey.startsWith("utm_") || "gclid".equals(decodedKey)
                            || "fbclid".equals(decodedKey) || "msclkid".equals(decodedKey)
                            || "mc_cid".equals(decodedKey) || "mc_eid".equals(decodedKey)) continue;
                    kept.add(pair);
                }
            }
            java.util.Collections.sort(kept, String.CASE_INSENSITIVE_ORDER);
            String query = kept.isEmpty() ? "" : "?" + join(kept, "&");
            if (!"http".equals(scheme) && !"https".equals(scheme)) return value.trim();
            String authorityHost = host.indexOf(':') >= 0 && !host.startsWith("[") ? "[" + host + "]" : host;
            return scheme + "://" + authorityHost + (port < 0 ? "" : ":" + port) + path + query;
        } catch (Exception ignored) {
            String fallback = value.trim();
            int hash = fallback.indexOf('#');
            return hash >= 0 ? fallback.substring(0, hash) : fallback;
        }
    }

    private static String join(List<String> values, String separator) {
        StringBuilder out = new StringBuilder();
        for (String value : values) {
            if (out.length() > 0) out.append(separator);
            out.append(value);
        }
        return out.toString();
    }
    static boolean isHttp(String value) { return value!=null && (value.startsWith("https://")||value.startsWith("http://")); }
    static String enc(String value) throws Exception { return URLEncoder.encode(value,"UTF-8"); }
    static String stripTags(String value) { return value==null?"":value.replaceAll("(?is)<[^>]+>"," "); }
    static String clean(String value) {
        return value==null?"":value.replace("&amp;","&").replace("&quot;","\\\"").replace("&#39;","'")
            .replace("&lt;","<").replace("&gt;",">").replaceAll("\\\\s+"," ").trim();
    }
    private static String decodeRedirect(String value) {
        try { String target=Uri.parse(value).getQueryParameter("uddg"); return target==null?value:target; }
        catch(Exception ignored) { return value; }
    }
}