package com.termux.app.api.file;

import java.net.IDN;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Pattern;

/** Pure-Java URL classifier for shared text; deliberately has no Android runtime dependency. */
final class SharedTextUrlClassifier {
    private static final Pattern MAGNET = Pattern.compile(
        "^magnet:\\?xt=urn:btih:.*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern DOMAIN = Pattern.compile(
        "^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern IPV4 = Pattern.compile(
        "^(?:[0-9]{1,3}\\.){3}[0-9]{1,3}$");

    private SharedTextUrlClassifier() {}

    static boolean isUrl(String text) {
        if (text == null || text.isEmpty() || !text.equals(text.trim())) return false;
        if (MAGNET.matcher(text).matches()) return true;

        String candidate = text.contains("://") ? text : "https://" + text;
        try {
            URI uri = new URI(candidate);
            String scheme = uri.getScheme();
            if (scheme == null) return false;
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme) && !"ftp".equals(scheme)) {
                return false;
            }

            String host = uri.getHost();
            if (host == null || host.isEmpty()) return false;
            String asciiHost = IDN.toASCII(host).toLowerCase(Locale.ROOT);
            if (DOMAIN.matcher(asciiHost).matches()) return true;
            if (IPV4.matcher(asciiHost).matches()) {
                String[] octets = asciiHost.split("\\.");
                for (String octet : octets) {
                    if (Integer.parseInt(octet) > 255) return false;
                }
                return true;
            }
            return false;
        } catch (URISyntaxException | IllegalArgumentException error) {
            return false;
        }
    }
}
