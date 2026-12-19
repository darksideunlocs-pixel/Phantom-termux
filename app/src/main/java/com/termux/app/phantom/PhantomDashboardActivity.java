package com.termux.app.phantom;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;
import javax.crypto.Cipher;
import java.util.concurrent.Executor;

/** Native Android 14+ landing page for Phantom Reaper Nightmare God. */
public class PhantomDashboardActivity extends FragmentActivity {
    private EditText noteInput;
    private TextView status;
    private BiometricPrompt biometricPrompt;
    private Cipher pendingCipher;
    private boolean pendingSave;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("PHANTOM REAPER NIGHTMARE GOD");
        buildInterface();
        configureBiometrics();
        refreshStatus();
    }

    private void buildInterface() {
        int pad = dp(20);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(pad, pad, pad, pad);
        page.setBackgroundColor(0xFF10131B);

        TextView title = new TextView(this);
        title.setText("PHANTOM REAPER\nNIGHTMARE GOD");
        title.setTextColor(0xFFE7ECF5);
        title.setTextSize(25);
        title.setGravity(Gravity.CENTER);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        page.addView(title, matchWrap());

        TextView subtitle = new TextView(this);
        subtitle.setText("ANDROID SECURITY COMPANION  •  v0.4");
        subtitle.setTextColor(0xFF8CA7C8);
        subtitle.setTextSize(12);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, dp(10), 0, dp(24));
        page.addView(subtitle, matchWrap());

        TextView vaultTitle = new TextView(this);
        vaultTitle.setText("PARTICLE VAULT");
        vaultTitle.setTextColor(0xFF63D6C5);
        vaultTitle.setTextSize(16);
        vaultTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        page.addView(vaultTitle, matchWrap());

        TextView explanation = new TextView(this);
        explanation.setText("Your note is encrypted with AES-256-GCM. The key stays in Android Keystore and each save or unlock requires a strong biometric.");
        explanation.setTextColor(0xFFBAC4D3);
        explanation.setTextSize(14);
        explanation.setPadding(0, dp(8), 0, dp(12));
        page.addView(explanation, matchWrap());

        noteInput = new EditText(this);
        noteInput.setTextColor(0xFFFFFFFF);
        noteInput.setHintTextColor(0xFF8793A4);
        noteInput.setHint("Private note or secret");
        noteInput.setMinLines(3);
        noteInput.setGravity(Gravity.TOP | Gravity.START);
        noteInput.setPadding(dp(12), dp(12), dp(12), dp(12));
        noteInput.setBackgroundColor(0xFF252C39);
        page.addView(noteInput, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(132)));

        page.addView(actionButton("Save encrypted note (biometric)", v -> beginSave()), spaced());
        page.addView(actionButton("Unlock saved note (biometric)", v -> beginUnlock()), spaced());
        page.addView(actionButton("Delete saved note", v -> {
            PhantomVault.clear(this);
            noteInput.setText("");
            refreshStatus();
            toast("Encrypted note deleted.");
        }), spaced());

        TextView divider = new TextView(this);
        divider.setText("SECURITY WORKSPACE");
        divider.setTextColor(0xFF63D6C5);
        divider.setTextSize(16);
        divider.setTypeface(null, android.graphics.Typeface.BOLD);
        divider.setPadding(0, dp(28), 0, dp(8));
        page.addView(divider, matchWrap());

        page.addView(actionButton("Launch Phantom Search", v ->
                startActivity(new Intent(this, PhantomSearchActivity.class))), spaced());

        page.addView(actionButton("Open Phantom Tool Catalog v0.5", v ->
                startActivity(new Intent(this, PhantomToolCatalogActivity.class))), spaced());

        page.addView(actionButton("Open Termux terminal", v ->
                startActivity(new Intent(this, com.termux.app.TermuxActivity.class))), spaced());

        status = new TextView(this);
        status.setTextColor(0xFFBAC4D3);
        status.setTextSize(13);
        status.setPadding(0, dp(22), 0, dp(8));
        page.addView(status, matchWrap());

        TextView footer = new TextView(this);
        footer.setText("Local-only vault • No cloud sync • No hidden access");
        footer.setTextColor(0xFF718096);
        footer.setTextSize(11);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(18), 0, 0);
        page.addView(footer, matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        setContentView(scroll);
    }

    private void configureBiometrics() {
        Executor executor = ContextCompat.getMainExecutor(this);
        biometricPrompt = new BiometricPrompt(this, executor, new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                super.onAuthenticationSucceeded(result);
                try {
                    Cipher cipher = result.getCryptoObject() == null ? null : result.getCryptoObject().getCipher();
                    if (cipher == null) throw new IllegalStateException("Secure biometric cipher was not returned.");
                    if (pendingSave) {
                        PhantomVault.save(PhantomDashboardActivity.this, cipher, noteInput.getText().toString());
                        toast("Encrypted note saved in app-private storage.");
                    } else {
                        noteInput.setText(PhantomVault.unlock(PhantomDashboardActivity.this, cipher));
                        toast("Vault unlocked.");
                    }
                    refreshStatus();
                } catch (Exception e) {
                    showError("Vault operation failed: " + safeMessage(e));
                } finally {
                    pendingCipher = null;
                }
            }

            @Override
            public void onAuthenticationError(int errorCode, CharSequence errString) {
                super.onAuthenticationError(errorCode, errString);
                pendingCipher = null;
                setStatus("Biometric authentication cancelled or unavailable: " + errString);
            }

            @Override
            public void onAuthenticationFailed() {
                super.onAuthenticationFailed();
                setStatus("Biometric not recognized. Try again.");
            }
        });
    }

    private void beginSave() {
        String clearText = noteInput.getText().toString();
        if (clearText.trim().isEmpty()) {
            toast("Enter a note before saving.");
            return;
        }
        try {
            pendingSave = true;
            pendingCipher = PhantomVault.newEncryptCipher();
            launchBiometric("Confirm identity to encrypt and save your note");
        } catch (Exception e) {
            showError("Cannot prepare secure vault: " + safeMessage(e));
        }
    }

    private void beginUnlock() {
        if (!PhantomVault.exists(this)) {
            toast("No saved note. Enter a note and save it first.");
            return;
        }
        try {
            pendingSave = false;
            pendingCipher = PhantomVault.newDecryptCipher(this);
            launchBiometric("Confirm identity to decrypt your saved note");
        } catch (Exception e) {
            showError("Cannot prepare vault unlock: " + safeMessage(e));
        }
    }

    private void launchBiometric(String subtitle) {
        int result = BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG);
        if (result != BiometricManager.BIOMETRIC_SUCCESS) {
            pendingCipher = null;
            showError("A strong enrolled biometric is required. Enroll a supported fingerprint or face unlock in Android Settings.");
            return;
        }
        BiometricPrompt.PromptInfo prompt = new BiometricPrompt.PromptInfo.Builder()
                .setTitle("PHANTOM PARTICLE VAULT")
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setConfirmationRequired(false)
                .build();
        biometricPrompt.authenticate(prompt, new BiometricPrompt.CryptoObject(pendingCipher));
    }

    private void refreshStatus() {
        boolean saved = PhantomVault.exists(this);
        int biometric = BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG);
        String bioState = biometric == BiometricManager.BIOMETRIC_SUCCESS
                ? "Strong biometric ready (Android selects enrolled fingerprint or face)."
                : "Strong biometric not enrolled or unavailable on this device.";
        setStatus("Vault note: " + (saved ? "encrypted note stored" : "not initialized") + "\n" + bioState
                + "\nEncryption: AES-256-GCM • Key: Android Keystore • API: " + android.os.Build.VERSION.SDK_INT);
    }

    private Button actionButton(String label, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setOnClickListener(listener);
        return button;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams spaced() {
        LinearLayout.LayoutParams params = matchWrap();
        params.topMargin = dp(8);
        return params;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void setStatus(String message) {
        if (status != null) status.setText(message);
    }

    private void showError(String message) {
        setStatus(message);
        toast(message);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private String safeMessage(Exception error) {
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }
}
