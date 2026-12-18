package com.termux.app.phantom;

/** One normalized result from a public search provider or crawler. */
public final class PhantomSearchResult {
    public final String title;
    public final String url;
    public final String snippet;
    public final String provider;

    public PhantomSearchResult(String title, String url, String snippet, String provider) {
        this.title = title == null || title.trim().isEmpty() ? url : title.trim();
        this.url = url == null ? "" : url.trim();
        this.snippet = snippet == null ? "" : snippet.trim();
        this.provider = provider == null ? "Unknown" : provider;
    }
}
