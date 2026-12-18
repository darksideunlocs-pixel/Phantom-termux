package com.termux.app.phantom;

import android.net.Uri;
import java.net.InetAddress;
import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Conservative same-host public-page spider. Honors robots.txt Disallow rules. */
public final class PhantomSpider {
    private static final Pattern LINK = Pattern.compile("(?is)<a[^>]+href\\s*=\\s*[\"']([^\"'#]+)[\"'][^>]*>(.*?)</a>");
    private PhantomSpider() {}

    public static List<PhantomSearchResult> crawl(String startUrl, int maxPages) throws Exception {
        Uri start = Uri.parse(startUrl);
        String host = start.getHost();
        if (!PhantomSearchEngine.isHttp(startUrl) || host == null) throw new IllegalArgumentException("Enter a valid http(s) URL.");
        if (isPrivateHost(host)) throw new IllegalArgumentException("Private or local network targets are not crawled.");
        int limit = Math.max(1, Math.min(maxPages, 20));
        Set<String> visited = new HashSet<>();
        Set<String> denied = readRobots(start);
        Queue<String> queue = new ArrayDeque<>();
        List<PhantomSearchResult> pages = new ArrayList<>();
        queue.add(startUrl);
        while (!queue.isEmpty() && pages.size() < limit) {
            String current = queue.remove();
            if (!visited.add(current) || denied(current, denied)) continue;
            String html;
            try { html = PhantomSearchEngine.get(current, "text/html"); }
            catch (Exception error) { continue; }
            if (html.length() > 1_500_000) html = html.substring(0, 1_500_000);
            String title = extractTitle(html);
            pages.add(new PhantomSearchResult(title.isEmpty() ? current : title, current,
                PhantomSearchEngine.clean(PhantomSearchEngine.stripTags(html)).substring(0,
                    Math.min(220, PhantomSearchEngine.clean(PhantomSearchEngine.stripTags(html)).length())), "Spider"));
            Matcher matcher = LINK.matcher(html);
            while (matcher.find() && queue.size() < limit * 5) {
                String candidate;
                try { candidate = URI.create(current).resolve(matcher.group(1)).toString(); }
                catch (Exception invalidLink) { continue; }
                Uri link = Uri.parse(candidate);
                if (host.equalsIgnoreCase(link.getHost()) && PhantomSearchEngine.isHttp(candidate) && !visited.contains(candidate))
                    queue.add(candidate);
            }
            try { Thread.sleep(350L); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
        }
        return pages;
    }

    private static boolean isPrivateHost(String host) {
        try {
            String lower = host.toLowerCase(Locale.ROOT);
            if ("localhost".equals(lower) || lower.endsWith(".local")) return true;
            InetAddress address = InetAddress.getByName(host);
            return address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress();
        } catch (Exception e) { return true; }
    }

    private static Set<String> readRobots(Uri start) {
        Set<String> rules = new HashSet<>();
        try {
            String robots = PhantomSearchEngine.get(start.getScheme() + "://" + start.getHost() + "/robots.txt", "text/plain");
            boolean applies = false;
            for (String line : robots.split("\\r?\\n")) {
                String value = line.split("#", 2)[0].trim();
                int colon = value.indexOf(':');
                if (colon < 0) continue;
                String key = value.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                String data = value.substring(colon + 1).trim();
                if ("user-agent".equals(key)) applies = "*".equals(data) || "phantomsearch".equalsIgnoreCase(data);
                else if ("disallow".equals(key) && applies && !data.isEmpty()) rules.add(data);
            }
        } catch (Exception ignored) { /* unavailable robots file: do not infer a blanket ban */ }
        return rules;
    }

    private static boolean denied(String url, Set<String> rules) {
        String path = Uri.parse(url).getEncodedPath();
        if (path == null) path = "/";
        for (String rule : rules) if (path.startsWith(rule)) return true;
        return false;
    }

    private static String extractTitle(String html) {
        Matcher matcher = Pattern.compile("(?is)<title[^>]*>(.*?)</title>").matcher(html);
        return matcher.find() ? PhantomSearchEngine.clean(matcher.group(1)) : "";
    }
}
