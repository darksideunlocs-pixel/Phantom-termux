package com.termux.phantom.assistant;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;

/**
 * FULL-edition voice/command helper.
 * It only suggests a small allowlist of ordinary local Termux commands.
 * It never executes commands; the user reviews and copies them into the terminal.
 */
public final class PhantomAssistantActivity extends Activity {
    private static final int REQUEST_SPEECH = 4102;
    private EditText request;
    private TextView suggestion;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xff111827);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(24), dp(20), dp(20));

        TextView title = new TextView(this);
        title.setText("PHANTOM TERMUX — Assistant");
        title.setTextSize(22);
        title.setTextColor(0xffe5e7eb);
        content.addView(title);

        TextView note = new TextView(this);
        note.setText("Voice input and safe command suggestions. Commands are never run automatically.");
        note.setTextColor(0xff9ca3af);
        note.setPadding(0, dp(8), 0, dp(16));
        content.addView(note);

        request = new EditText(this);
        request.setSingleLine(false);
        request.setMinLines(2);
        request.setHint("Try: update packages, list installed packages, show files");
        content.addView(request, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button speak = new Button(this);
        speak.setText("Speak request");
        speak.setOnClickListener(v -> startSpeech());
        content.addView(speak);

        Button makeSuggestion = new Button(this);
        makeSuggestion.setText("Suggest safe command");
        makeSuggestion.setOnClickListener(v -> suggestion.setText(suggest(request.getText().toString())));
        content.addView(makeSuggestion);

        suggestion = new TextView(this);
        suggestion.setText("A reviewed command suggestion will appear here.");
        suggestion.setTextColor(0xffd1d5db);
        suggestion.setTextSize(16);
        suggestion.setPadding(0, dp(18), 0, dp(18));
        content.addView(suggestion);

        Button copy = new Button(this);
        copy.setText("Copy suggestion");
        copy.setOnClickListener(v -> {
            String value = suggestion.getText().toString();
            if (value.startsWith("Suggested command: ")) {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("PHANTOM command", value.substring(19)));
                Toast.makeText(this, "Command copied. Review it before running.", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "Generate a supported suggestion first.", Toast.LENGTH_SHORT).show();
            }
        });
        content.addView(copy);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        setContentView(scroll);
    }

    private void startSpeech() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a Termux task");
        try {
            startActivityForResult(intent, REQUEST_SPEECH);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No speech recognition service is available.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SPEECH && resultCode == RESULT_OK && data != null) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) request.setText(results.get(0));
        }
    }

    private String suggest(String raw) {
        String text = raw == null ? "" : raw.toLowerCase(Locale.ROOT).trim();
        if (text.contains("update") || text.contains("upgrade")) return "Suggested command: pkg update && pkg upgrade";
        if (text.contains("installed") || text.contains("list packages")) return "Suggested command: pkg list-installed";
        if (text.contains("storage")) return "Suggested command: termux-setup-storage";
        if (text.contains("current directory") || text.equals("where am i") || text.contains("show files"))
            return "Suggested command: pwd && ls -la";
        if (text.equals("help") || text.contains("termux help")) return "Suggested command: pkg help";
        return "No safe built-in match. Try: update packages, list installed packages, set up storage, or show files.";
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
