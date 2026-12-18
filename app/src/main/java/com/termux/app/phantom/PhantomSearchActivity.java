package com.termux.app.phantom;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native search, crawl and download workspace. */
public class PhantomSearchActivity extends Activity {
    private final ExecutorService worker = Executors.newFixedThreadPool(3);
    private final List<PhantomSearchResult> currentResults = new ArrayList<>();
    private LinearLayout resultList;
    private TextView status;
    private EditText query;
    private EditText crawlUrl;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("PHANTOM SEARCH v0.2");
        int pad = dp(16);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(0xFF10131B);

        TextView heading = new TextView(this);
        heading.setText("PHANTOM SEARCH");
        heading.setTextColor(0xFFE7ECF5);
        heading.setTextSize(24);
        heading.setTypeface(null, 1);
        root.addView(heading);

        query = new EditText(this);
        query.setSingleLine(true);
        query.setHint("Search the public web");
        query.setTextColor(0xFFFFFFFF);
        query.setHintTextColor(0xFF8793A4);
        root.addView(query, matchWrap());

        root.addView(button("Search all providers", v -> runSearch()), spaced());
        TextView providers = new TextView(this);
        providers.setText("Providers: DuckDuckGo HTML • Bing RSS • Wikipedia API\nProvider failures are isolated; results are merged and de-duplicated.");
        providers.setTextColor(0xFF9EADC0);
        providers.setTextSize(12);
        providers.setPadding(0, dp(8), 0, dp(14));
        root.addView(providers);

        TextView crawlHeading = new TextView(this);
        crawlHeading.setText("PUBLIC SITE SPIDER");
        crawlHeading.setTextColor(0xFF63D6C5);
        crawlHeading.setTextSize(15);
        crawlHeading.setTypeface(null, 1);
        root.addView(crawlHeading);

        crawlUrl = new EditText(this);
        crawlUrl.setSingleLine(true);
        crawlUrl.setHint("https://example.org/");
        crawlUrl.setTextColor(0xFFFFFFFF);
        crawlUrl.setHintTextColor(0xFF8793A4);
        root.addView(crawlUrl, matchWrap());
        root.addView(button("Crawl up to 10 same-host pages", v -> runCrawl()), spaced());

        status = new TextView(this);
        status.setTextColor(0xFFBAC4D3);
        status.setText("Ready. Search providers require an internet connection.");
        status.setPadding(0, dp(12), 0, dp(8));
        root.addView(status);

        resultList = new LinearLayout(this);
        resultList.setOrientation(LinearLayout.VERTICAL);
        ScrollView resultsScroll = new ScrollView(this);
        resultsScroll.addView(resultList);
        root.addView(resultsScroll, new LinearLayout.LayoutParams(-1, 0, 1));

        setContentView(root);
    }

    private void runSearch() {
        String text = query.getText().toString().trim();
        if (text.isEmpty()) { toast("Enter a search query."); return; }
        status.setText("Searching DuckDuckGo, Bing RSS and Wikipedia…");
        resultList.removeAllViews();
        worker.execute(() -> {
            List<PhantomSearchResult> found = PhantomSearchEngine.search(text);
            runOnUiThread(() -> showResults(found, "Search complete: " + found.size() + " unique results."));
        });
    }

    private void runCrawl() {
        String address = crawlUrl.getText().toString().trim();
        if (!PhantomSearchEngine.isHttp(address)) { toast("Enter a valid http:// or https:// URL."); return; }
        status.setText("Spider running. Same-host only; robots.txt restrictions are applied.");
        worker.execute(() -> {
            try {
                List<PhantomSearchResult> found = PhantomSpider.crawl(address, 10);
                runOnUiThread(() -> showResults(found, "Spider complete: " + found.size() + " pages collected."));
            } catch (Exception e) {
                runOnUiThread(() -> status.setText("Spider error: " + (e.getMessage() == null ? "request failed" : e.getMessage())));
            }
        });
    }

    private void showResults(List<PhantomSearchResult> found, String message) {
        currentResults.clear();
        currentResults.addAll(found);
        resultList.removeAllViews();
        status.setText(message);
        if (found.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No results returned. A provider may be unavailable or rate-limited.");
            empty.setTextColor(0xFFBAC4D3);
            resultList.addView(empty);
            return;
        }
        for (PhantomSearchResult item : found) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(10), dp(10), dp(10), dp(10));
            card.setBackgroundColor(0xFF202735);
            LinearLayout.LayoutParams cardParams = matchWrap();
            cardParams.bottomMargin = dp(8);
            TextView title = new TextView(this);
            title.setText(item.title);
            title.setTextColor(0xFF8DC8FF);
            title.setTextSize(16);
            title.setTypeface(null, 1);
            title.setOnClickListener(v -> open(item.url));
            card.addView(title);
            TextView detail = new TextView(this);
            detail.setText(item.provider + "  •  " + item.url + (item.snippet.isEmpty() ? "" : "\n" + item.snippet));
            detail.setTextColor(0xFFBAC4D3);
            detail.setTextSize(12);
            detail.setPadding(0, dp(5), 0, dp(8));
            card.addView(detail);
            Button download = button("Download page / result", v -> download(item));
            card.addView(download);
            resultList.addView(card, cardParams);
        }
    }

    private void download(PhantomSearchResult item) {
        try {
            DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            String fileName = safeFileName(item.title) + ".html";
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(item.url));
            request.setTitle(item.title);
            request.setDescription("Downloaded by Phantom Search");
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "PhantomSearch/" + fileName);
            manager.enqueue(request);
            toast("Download queued: Downloads/PhantomSearch/" + fileName);
        } catch (Exception e) {
            toast("Could not queue download: " + (e.getMessage() == null ? "invalid URL" : e.getMessage()));
        }
    }

    private void open(String address) {
        try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(address))); }
        catch (Exception e) { toast("No browser can open this result."); }
    }
    private String safeFileName(String value) {
        String safe = value.replaceAll("[^A-Za-z0-9._-]+", "_");
        return safe.length() > 70 ? safe.substring(0, 70) : (safe.isEmpty() ? "search_result" : safe);
    }
    private Button button(String label, View.OnClickListener action) {
        Button b = new Button(this); b.setText(label); b.setAllCaps(false); b.setOnClickListener(action); return b;
    }
    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(-1, -2); }
    private LinearLayout.LayoutParams spaced() { LinearLayout.LayoutParams p = matchWrap(); p.topMargin = dp(6); return p; }
    private int dp(int v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }
    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
    @Override protected void onDestroy() { super.onDestroy(); worker.shutdownNow(); }
}
