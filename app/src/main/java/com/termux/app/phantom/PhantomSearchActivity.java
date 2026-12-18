package com.termux.app.phantom;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.provider.MediaStore;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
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
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.AdapterView;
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
    private EditText filterText;
    private Spinner providerFilter;
    private Spinner typeFilter;
    private String resultMessage = "";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("PHANTOM SEARCH v0.5");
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
        root.addView(button("Check provider health", v -> runHealthCheck()), spaced());
        root.addView(button("Manage custom search providers", v -> showProviderManager()), spaced());
        root.addView(button("Export results as JSON", v -> exportResults(true)), spaced());
        root.addView(button("Export results as CSV", v -> exportResults(false)), spaced());

        TextView filterHeading = new TextView(this);
        filterHeading.setText("RESULT FILTERS");
        filterHeading.setTextColor(0xFF63D6C5);
        filterHeading.setTextSize(14);
        filterHeading.setPadding(0, dp(12), 0, dp(4));
        root.addView(filterHeading);
        filterText = new EditText(this);
        filterText.setSingleLine(true);
        filterText.setHint("Filter title, URL or snippet");
        filterText.setTextColor(0xFFFFFFFF);
        filterText.setHintTextColor(0xFF8793A4);
        root.addView(filterText, matchWrap());
        providerFilter = new Spinner(this);
        typeFilter = new Spinner(this);
        root.addView(providerFilter, matchWrap());
        root.addView(typeFilter, matchWrap());
        refreshProviderFilter();
        ArrayAdapter<String> types = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item,
                Arrays.asList("All result types", "Web", "Academic", "Archive"));
        types.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        typeFilter.setAdapter(types);
        AdapterView.OnItemSelectedListener filterListener = new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { renderFilteredResults(); }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        };
        providerFilter.setOnItemSelectedListener(filterListener);
        typeFilter.setOnItemSelectedListener(filterListener);
        filterText.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { renderFilteredResults(); }
            @Override public void afterTextChanged(Editable e) {}
        });
        TextView providers = new TextView(this);
        providers.setText("Built-in: DuckDuckGo • Bing RSS • Wikipedia • OpenAlex • Crossref • Internet Archive\nCustom JSON/RSS providers • health checks • parallel merge • URL de-duplication.");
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
        status.setText("Searching built-in and enabled custom providers in parallel…");
        resultList.removeAllViews();
        worker.execute(() -> {
            List<PhantomSearchResult> found = PhantomSearchEngine.search(this, text);
            runOnUiThread(() -> showResults(found, "Search complete: " + found.size() + " unique results."));
        });
    }

    private void runHealthCheck() {
        status.setText("Checking built-in and custom provider endpoints…");
        worker.execute(() -> {
            String result = PhantomSearchEngine.checkProviders(this);
            String customChecks = PhantomSearchProviderManager.checkProviders(this);
            String summary = PhantomSearchEngine.healthReport(this) + "\nCustom providers:\n" + PhantomSearchProviderManager.healthReport(this);
            runOnUiThread(() -> {
                status.setText("Provider health check complete:\n" + result + "\nHealth / failover state:\n" + summary);
            });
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
        resultMessage = message;
        refreshProviderFilter();
        renderFilteredResults();
    }

    private void refreshProviderFilter() {
        if (providerFilter == null) return;
        List<String> names = new ArrayList<>();
        names.add("All providers");
        names.addAll(Arrays.asList("DuckDuckGo", "Bing RSS", "Google News RSS", "GDELT", "Wikipedia", "OpenAlex", "Crossref", "Internet Archive", "arXiv", "PubMed"));
        for (PhantomSearchProviderManager.Provider p : PhantomSearchProviderManager.list(this)) {
            if (!names.contains(p.name)) names.add(p.name);
        }
        String selected = providerFilter.getSelectedItem() == null ? "All providers" : providerFilter.getSelectedItem().toString();
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        providerFilter.setAdapter(adapter);
        int index = names.indexOf(selected);
        providerFilter.setSelection(index < 0 ? 0 : index);
    }

    private void renderFilteredResults() {
        if (resultList == null) return;
        resultList.removeAllViews();
        String provider = providerFilter == null || providerFilter.getSelectedItem() == null ? "All providers" : providerFilter.getSelectedItem().toString();
        String type = typeFilter == null || typeFilter.getSelectedItem() == null ? "All result types" : typeFilter.getSelectedItem().toString();
        String term = filterText == null ? "" : filterText.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
        int shown = 0;
        for (PhantomSearchResult item : currentResults) {
            if (!"All providers".equals(provider) && !provider.equals(item.provider)) continue;
            boolean academic = "OpenAlex".equals(item.provider) || "Crossref".equals(item.provider) || "arXiv".equals(item.provider) || "PubMed".equals(item.provider);
            boolean archive = "Internet Archive".equals(item.provider);
            if ("Academic".equals(type) && !academic) continue;
            if ("Archive".equals(type) && !archive) continue;
            if ("Web".equals(type) && (academic || archive)) continue;
            String haystack = (item.title + " " + item.url + " " + item.snippet).toLowerCase(java.util.Locale.ROOT);
            if (!term.isEmpty() && !haystack.contains(term)) continue;
            shown++;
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
            card.addView(button("Download page / result", v -> download(item)));
            resultList.addView(card, cardParams);
        }
        status.setText((resultMessage.isEmpty() ? "Ready." : resultMessage) + " Showing " + shown + " of " + currentResults.size() + " results.");
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText(currentResults.isEmpty() ? "No results yet. Run a search." : "No results match the current filters.");
            empty.setTextColor(0xFFBAC4D3);
            resultList.addView(empty);
        }
    }

    private void showProviderManager() {
        List<PhantomSearchProviderManager.Provider> providers = PhantomSearchProviderManager.list(this);
        String[] options = new String[providers.size() + 1];
        options[0] = "＋ Add a custom provider";
        for (int i = 0; i < providers.size(); i++) {
            PhantomSearchProviderManager.Provider p = providers.get(i);
            options[i + 1] = p.name + (p.enabled ? "  • enabled" : "  • disabled") + "  • " + p.format.toUpperCase(java.util.Locale.ROOT);
        }
        new AlertDialog.Builder(this).setTitle("CUSTOM PROVIDER MANAGER")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) { showAddProviderDialog(); return; }
                    PhantomSearchProviderManager.Provider p = providers.get(which - 1);
                    String[] actions = {p.enabled ? "Disable provider" : "Enable provider", "Edit provider", "Remove provider"};
                    new AlertDialog.Builder(this).setTitle(p.name).setItems(actions, (d, action) -> {
                        if (action == 0) PhantomSearchProviderManager.setEnabled(this, p.name, !p.enabled);
                        else if (action == 1) { showEditProviderDialog(p); return; }
                        else PhantomSearchProviderManager.remove(this, p.name);
                        refreshProviderFilter();
                        toast("Provider settings updated.");
                    }).show();
                }).setNegativeButton("Close", null).show();
    }

    private void showEditProviderDialog(PhantomSearchProviderManager.Provider provider) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), dp(4));
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setText(provider.name);
        name.setHint("Provider name");
        EditText template = new EditText(this);
        template.setSingleLine(true);
        template.setText(provider.template);
        template.setHint("https://search.example/api?q={query}");
        EditText format = new EditText(this);
        format.setSingleLine(true);
        format.setText(provider.format);
        format.setHint("Format: json or rss");
        form.addView(name, matchWrap());
        form.addView(template, matchWrap());
        form.addView(format, matchWrap());
        new AlertDialog.Builder(this).setTitle("EDIT CUSTOM SEARCH PROVIDER")
                .setMessage("The endpoint must remain public HTTPS. Private/local hosts and credentials are blocked. Keep {query} in the URL.")
                .setView(form)
                .setPositiveButton("Save changes", (d, w) -> {
                    try {
                        PhantomSearchProviderManager.edit(this, provider.name, name.getText().toString(),
                                template.getText().toString(), format.getText().toString());
                        refreshProviderFilter();
                        toast("Provider updated.");
                    } catch (Exception e) {
                        toast(e.getMessage() == null ? "Provider could not be updated." : e.getMessage());
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void showAddProviderDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), dp(4));
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("Provider name");
        EditText template = new EditText(this);
        template.setSingleLine(true);
        template.setHint("https://search.example/api?q={query}");
        EditText format = new EditText(this);
        format.setSingleLine(true);
        format.setHint("Format: json or rss (default json)");
        form.addView(name, matchWrap());
        form.addView(template, matchWrap());
        form.addView(format, matchWrap());
        new AlertDialog.Builder(this).setTitle("ADD CUSTOM SEARCH PROVIDER")
                .setMessage("Use a public HTTPS endpoint with {query}. JSON must contain results/items with title, url and optional snippet. RSS feeds are also supported.")
                .setView(form)
                .setPositiveButton("Save provider", (d, w) -> {
                    try {
                        String f = format.getText().toString().trim();
                        PhantomSearchProviderManager.add(this, name.getText().toString(), template.getText().toString(), f.isEmpty() ? "json" : f);
                        refreshProviderFilter();
                        toast("Custom provider added and enabled.");
                    } catch (Exception e) {
                        toast(e.getMessage() == null ? "Provider could not be saved." : e.getMessage());
                    }
                }).setNegativeButton("Cancel", null).show();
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

    private void exportResults(boolean jsonFormat) {
        if (currentResults.isEmpty()) { toast("Run a search or crawl first."); return; }
        worker.execute(() -> {
            try {
                String fileName = "phantom-search-" + System.currentTimeMillis() + (jsonFormat ? ".json" : ".csv");
                String mime = jsonFormat ? "application/json" : "text/csv";
                String body;
                if (jsonFormat) {
                    JSONArray rows = new JSONArray();
                    for (PhantomSearchResult item : currentResults) {
                        JSONObject row = new JSONObject();
                        row.put("title", item.title);
                        row.put("url", item.url);
                        row.put("snippet", item.snippet);
                        row.put("provider", item.provider);
                        rows.put(row);
                    }
                    body = rows.toString(2);
                } else {
                    StringBuilder csv = new StringBuilder("title,url,snippet,provider\n");
                    for (PhantomSearchResult item : currentResults) {
                        csv.append(csvCell(item.title)).append(',')
                            .append(csvCell(item.url)).append(',')
                            .append(csvCell(item.snippet)).append(',')
                            .append(csvCell(item.provider)).append('\n');
                    }
                    body = csv.toString();
                }
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                values.put(MediaStore.Downloads.MIME_TYPE, mime);
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PhantomSearch");
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new java.io.IOException("Android could not create the download file.");
                try (OutputStream output = getContentResolver().openOutputStream(uri)) {
                    if (output == null) throw new java.io.IOException("Could not open exported file.");
                    output.write(body.getBytes(StandardCharsets.UTF_8));
                }
                runOnUiThread(() -> toast("Saved " + fileName + " to Downloads/PhantomSearch."));
            } catch (Exception e) {
                runOnUiThread(() -> toast("Export failed: " + (e.getMessage() == null ? "storage error" : e.getMessage())));
            }
        });
    }

    private String csvCell(String value) {
        String safe = value == null ? "" : value.replace("\"", "\"\"");
        return "\"" + safe + "\"";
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
