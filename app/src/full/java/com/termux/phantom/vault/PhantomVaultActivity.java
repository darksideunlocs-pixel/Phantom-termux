package com.termux.phantom.vault;

import android.os.Bundle;
import android.app.AlertDialog;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;

import com.termux.phantom.security.BiometricVault;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.Executor;

/**
 * FULL-only encrypted private note vault.
 * Each save/unlock requires a strong biometric prompt; plaintext is held only in this Activity.
 */
public final class PhantomVaultActivity extends AppCompatActivity {
    private EditText editor;
    private TextView status;
    private File vaultFile;
    private Executor executor;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE,
            android.view.WindowManager.LayoutParams.FLAG_SECURE);
        vaultFile=new File(getFilesDir(),"phantom-private-vault.bin");
        executor=ContextCompat.getMainExecutor(this);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18),dp(20),dp(18),dp(18));
        TextView title=new TextView(this);
        title.setText("PHANTOM encrypted vault");
        title.setTextSize(22);
        page.addView(title);
        status=new TextView(this);
        status.setText("Private data is encrypted with Android Keystore AES-256-GCM.");
        page.addView(status);
        editor=new EditText(this);
        editor.setHint("Private note");
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            editor.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        }
        editor.setMinLines(8);
        editor.setGravity(android.view.Gravity.TOP);
        page.addView(editor,new LinearLayout.LayoutParams(-1,0,1f));
        Button save=new Button(this);
        save.setText("Authenticate and encrypt/save");
        save.setOnClickListener(v->encryptAndSave());
        page.addView(save);
        Button unlock=new Button(this);
        unlock.setText("Authenticate and unlock");
        unlock.setOnClickListener(v->decryptAndOpen());
        page.addView(unlock);
        Button clear=new Button(this);
        clear.setText("Clear screen and lock");
        clear.setOnClickListener(v->{editor.setText("");status.setText("Screen cleared. Vault file remains encrypted.");});
        page.addView(clear);
        setContentView(page);
    }

    private BiometricPrompt prompt(BiometricPrompt.AuthenticationCallback callback) {
        return new BiometricPrompt(this,executor,callback);
    }

    private BiometricPrompt.PromptInfo promptInfo(String operation) {
        return new BiometricPrompt.PromptInfo.Builder()
            .setTitle("PHANTOM vault")
            .setSubtitle(operation)
            .setDescription("Authenticate to use the encrypted private vault.")
            .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText("Cancel")
            .build();
    }

    private void encryptAndSave() {
        final byte[] plain=editor.getText().toString().getBytes(StandardCharsets.UTF_8);
        try {
            final BiometricPrompt biometric=prompt(new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                    super.onAuthenticationSucceeded(result);
                    try {
                        byte[] sealed=BiometricVault.seal(result.getCryptoObject().getCipher(),plain);
                        File tempFile = new File(getFilesDir(), "phantom-private-vault.tmp");
                        try (FileOutputStream output = new FileOutputStream(tempFile)) {
                            output.write(sealed);
                            output.flush();
                            output.getFD().sync();
                        }
                        if (!tempFile.renameTo(vaultFile)) {
                            tempFile.delete();
                            throw new java.io.IOException("Could not atomically replace vault file");
                        }
                        java.util.Arrays.fill(sealed, (byte) 0);
                        status.setText("Encrypted vault saved.");
                        editor.setText("");
                    } catch(Exception e) { handleVaultException("Could not save encrypted vault",e); }
                    finally { java.util.Arrays.fill(plain, (byte) 0); }
                }
                @Override public void onAuthenticationError(int code,@NonNull CharSequence message) {
                    java.util.Arrays.fill(plain, (byte) 0);
                    status.setText("Authentication cancelled or failed: "+message);
                }
            });
            biometric.authenticate(promptInfo("Authenticate to encrypt and save"),new BiometricPrompt.CryptoObject(BiometricVault.newEncryptCipher()));
        } catch(Exception e) {
            java.util.Arrays.fill(plain, (byte) 0);
            handleVaultException("Could not prepare encryption",e);
        }
    }

    private void decryptAndOpen() {
        if(!vaultFile.isFile()) { status.setText("No saved vault exists yet."); return; }
        try {
            final byte[] sealed=readVaultFile();
            final BiometricPrompt biometric=prompt(new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                    super.onAuthenticationSucceeded(result);
                    try {
                        byte[] plain=BiometricVault.open(result.getCryptoObject().getCipher(),sealed);
                        editor.setText(new String(plain,StandardCharsets.UTF_8));
                        java.util.Arrays.fill(plain,(byte)0);
                        status.setText("Vault unlocked. Clear the screen when finished.");
                    } catch(Exception e) { handleVaultException("Authentication or vault integrity check failed",e); }
                }
                @Override public void onAuthenticationError(int code,@NonNull CharSequence message) {
                    status.setText("Vault remains locked: "+message);
                }
            });
            biometric.authenticate(promptInfo("Authenticate to unlock"),new BiometricPrompt.CryptoObject(BiometricVault.newDecryptCipher(sealed)));
        } catch(Exception e) { handleVaultException("Could not prepare vault unlock",e); }
    }

    @Override protected void onStop() {
        if (editor != null) editor.setText("");
        super.onStop();
    }

    private byte[] readVaultFile() throws Exception {
        try (FileInputStream input = new FileInputStream(vaultFile);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return output.toByteArray();
        }
    }

    private void handleVaultException(String prefix, Exception error) {
        Throwable current = error;
        boolean invalidated = false;
        while (current != null) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M && current instanceof KeyPermanentlyInvalidatedException) {
                invalidated = true;
                break;
            }
            current = current.getCause();
        }
        if (!invalidated) {
            showError(prefix,error);
            return;
        }
        new AlertDialog.Builder(this)
            .setTitle("Vault key invalidated")
            .setMessage("Android invalidated the biometric-bound encryption key, commonly after biometric enrollment changes. Existing vault contents cannot be recovered with this key. You can keep the encrypted file for forensic/manual backup, or explicitly delete it and reset the vault. Reset permanently destroys the old encrypted contents.")
            .setNegativeButton("Keep encrypted file", (dialog, which) ->
                status.setText("Key invalidated. Encrypted vault retained; reset not performed."))
            .setPositiveButton("Delete and reset", (dialog, which) -> {
                try {
                    BiometricVault.deleteKey();
                    if (vaultFile.exists() && !vaultFile.delete()) {
                        throw new java.io.IOException("Could not delete invalidated vault file");
                    }
                    File temp = new File(getFilesDir(), "phantom-private-vault.tmp");
                    if (temp.exists() && !temp.delete()) {
                        throw new java.io.IOException("Could not delete temporary vault file");
                    }
                    if (editor != null) editor.setText("");
                    status.setText("Vault reset. Create a new encrypted vault after biometric authentication.");
                } catch (Exception resetError) {
                    showError("Vault reset failed", resetError);
                }
            })
            .setCancelable(false)
            .show();
    }

    private void showError(String prefix,Exception e) {
        status.setText(prefix+": "+e.getClass().getSimpleName());
        Toast.makeText(this,prefix,Toast.LENGTH_LONG).show();
    }

    private int dp(int value) { return (int)(value*getResources().getDisplayMetrics().density+0.5f); }
}
