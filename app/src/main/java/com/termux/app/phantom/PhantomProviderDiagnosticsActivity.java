package com.termux.app.phantom;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;

/** Runs the same live endpoint/parser checks exposed in the search UI. */
public final class PhantomProviderDiagnosticsActivity extends Activity {
    private static final String TAG = "PhantomProviders";
    private TextView status;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("PHANTOM PROVIDER DIAGNOSTICS");
        status = new TextView(this);
        status.setTextSize(14);
        status.setPadding(24, 24, 24, 24);
        status.setText("Testing all ten built-in public search providers. Keep this screen open…");
        setContentView(status);
        Log.i(TAG, "PROVIDER_DIAGNOSTICS_BEGIN");
        new Thread(() -> {
            String report = PhantomSearchEngine.checkProviders(this);
            Log.i(TAG, report);
            Log.i(TAG, "PROVIDER_DIAGNOSTICS_COMPLETE");
            runOnUiThread(() -> status.setText(report + "\nDiagnostics complete. See CI log for each provider result."));
        }, "phantom-provider-check").start();
    }
}
