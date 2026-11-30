package com.termux.phantom.catalog;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Read-only catalog browser. Commands are copied only after a per-item confirmation. */
public final class PackageCatalogActivity extends Activity {
    private final List<JSONObject> packages = new ArrayList<>();
    private final List<JSONObject> sources = new ArrayList<>();
    private LinearLayout results;
    private EditText search;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            JSONObject root = new JSONObject(readAsset());
            JSONArray sourceArray = root.getJSONArray("sources");
            for (int i=0;i<sourceArray.length();i++) sources.add(sourceArray.getJSONObject(i));
            JSONArray packageArray = root.getJSONArray("packages");
            for (int i=0;i<packageArray.length();i++) packages.add(packageArray.getJSONObject(i));
        } catch (Exception e) {
            new AlertDialog.Builder(this).setTitle("Catalog unavailable")
                .setMessage("The bundled package catalog could not be read: " + e.getMessage())
                .setPositiveButton("Close", (d,w)->finish()).show();
            return;
        }

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16),dp(16),dp(16),dp(16));
        TextView title = new TextView(this);
        title.setText("PHANTOM package catalog");
        title.setTextSize(22);
        page.addView(title);
        TextView notice = new TextView(this);
        notice.setText("Browse only. No package is installed or command executed from this screen.");
        notice.setPadding(0,dp(6),0,dp(12));
        page.addView(notice);
        search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("Search name, purpose, source, compatibility");
        page.addView(search);
        ScrollView scroll = new ScrollView(this);
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(results);
        page.addView(scroll,new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,0,1f));
        setContentView(page);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int st,int c,int a) {}
            public void onTextChanged(CharSequence s,int st,int before,int count) { render(s.toString()); }
            public void afterTextChanged(Editable e) {}
        });
        render("");
    }

    private String readAsset() throws Exception {
        InputStream in=getAssets().open("phantom/packages.json");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[4096]; int n;
        while((n=in.read(buffer))!=-1) out.write(buffer,0,n);
        in.close();
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private void render(String query) {
        results.removeAllViews();
        String q=query.toLowerCase(Locale.ROOT).trim();
        int count=0;
        for(JSONObject item:packages) {
            String sourceId=item.optString("source");
            JSONObject source=findSource(sourceId);
            String hay=(item.optString("name")+" "+item.optString("purpose")+" "+
                item.optString("compatibility")+" "+(source==null?"":source.optString("name")))
                .toLowerCase(Locale.ROOT);
            if(!hay.contains(q)) continue;
            count++;
            TextView card=new TextView(this);
            String risk=item.optString("risk").toUpperCase(Locale.ROOT);
            card.setText(item.optString("name")+"  ["+risk+"]\n"+
                item.optString("purpose")+"\n"+(item.has("distribution")?"Target distribution: "+item.optString("distribution")+"\n":"")+"Package: "+item.optString("package")+
                "\nCompatibility: "+item.optString("compatibility")+
                "\nSource: "+(source==null?sourceId:source.optString("name"))+
                "\n"+(source==null?"":source.optString("url"))+
                (item.optBoolean("requires_authorization")?
                    "\nAuthorization required before network testing.":""));
            card.setTextSize(15);
            card.setPadding(dp(10),dp(12),dp(10),dp(12));
            results.addView(card);
            if(item.optBoolean("installable")) {
                TextView copy=new TextView(this);
                copy.setText("Review and copy install command");
                copy.setTextSize(14);
                copy.setPadding(dp(10),dp(8),dp(10),dp(14));
                copy.setOnClickListener(v->confirmCopy(item));
                results.addView(copy);
            }
        }
        if(count==0) {
            TextView empty=new TextView(this); empty.setText("No catalog entries match this search.");
            results.addView(empty);
        }
    }

    private JSONObject findSource(String id) {
        for(JSONObject source:sources) if(id.equals(source.optString("id"))) return source;
        return null;
    }

    private void confirmCopy(JSONObject item) {
        String pkg=item.optString("package");
        if(!pkg.matches("[A-Za-z0-9+._-]+")) return;
        String command="pkg install "+pkg;
        String warning="Copy this command to the clipboard? It will NOT run automatically.\n\n"+
            command+"\n\nReview the source and compatibility first.";
        if(item.optBoolean("requires_authorization"))
            warning+="\n\nOnly use this tool on networks you own or are explicitly authorized to test.";
        new AlertDialog.Builder(this).setTitle("Confirm package command")
            .setMessage(warning).setNegativeButton("Cancel",null)
            .setPositiveButton("Copy command",(d,w)->{
                ClipboardManager cb=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
                cb.setPrimaryClip(ClipData.newPlainText("PHANTOM package command",command));
            }).show();
    }

    private int dp(int value) {
        return (int)(value*getResources().getDisplayMetrics().density+0.5f);
    }
}
