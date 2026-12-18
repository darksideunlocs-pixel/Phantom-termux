package com.termux.app.phantom;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Android Keystore-backed AES-GCM vault. Cipher operations require a strong biometric. */
final class PhantomVault {
    private static final String STORE = "AndroidKeyStore";
    private static final String ALIAS = "phantom.reaper.nightmare.vault.v1";
    private static final String FILE_NAME = "phantom-vault.bin";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private PhantomVault() {}

    static Cipher newEncryptCipher() throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getKey(true));
        return cipher;
    }

    static Cipher newDecryptCipher(Context context) throws Exception {
        byte[] payload = readPayload(context);
        byte[] iv = new byte[IV_LENGTH];
        System.arraycopy(payload, 0, iv, 0, IV_LENGTH);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, getKey(false), new GCMParameterSpec(TAG_BITS, iv));
        return cipher;
    }

    static void save(Context context, Cipher cipher, String clearText) throws Exception {
        byte[] encrypted = cipher.doFinal(clearText.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        byte[] iv = cipher.getIV();
        byte[] payload = new byte[iv.length + encrypted.length];
        System.arraycopy(iv, 0, payload, 0, iv.length);
        System.arraycopy(encrypted, 0, payload, iv.length, encrypted.length);
        File target = new File(context.getFilesDir(), FILE_NAME);
        File temporary = new File(context.getFilesDir(), FILE_NAME + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporary)) {
            output.write(payload);
            output.getFD().sync();
        }
        if (!temporary.renameTo(target)) {
            temporary.delete();
            throw new IllegalStateException("Could not safely commit encrypted vault data.");
        }
    }

    static String unlock(Context context, Cipher cipher) throws Exception {
        byte[] payload = readPayload(context);
        byte[] encrypted = new byte[payload.length - IV_LENGTH];
        System.arraycopy(payload, IV_LENGTH, encrypted, 0, encrypted.length);
        return new String(cipher.doFinal(encrypted), java.nio.charset.StandardCharsets.UTF_8);
    }

    static boolean exists(Context context) {
        return new File(context.getFilesDir(), FILE_NAME).isFile();
    }

    static void clear(Context context) {
        new File(context.getFilesDir(), FILE_NAME).delete();
    }

    private static byte[] readPayload(Context context) throws Exception {
        File file = new File(context.getFilesDir(), FILE_NAME);
        if (!file.isFile()) throw new IllegalStateException("No saved vault note exists yet.");
        byte[] payload = Files.readAllBytes(file.toPath());
        if (payload.length <= IV_LENGTH) throw new IllegalStateException("Vault data is incomplete.");
        return payload;
    }

    private static SecretKey getKey(boolean createIfMissing) throws Exception {
        KeyStore keyStore = KeyStore.getInstance(STORE);
        keyStore.load(null);
        if (keyStore.containsAlias(ALIAS)) {
            KeyStore.Entry entry = keyStore.getEntry(ALIAS, null);
            if (!(entry instanceof KeyStore.SecretKeyEntry)) throw new IllegalStateException("Vault key entry is invalid.");
            return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
        }
        if (!createIfMissing) throw new IllegalStateException("Vault key is missing. Existing encrypted data cannot be decrypted.");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setInvalidatedByBiometricEnrollment(false)
                .build();
        generator.init(spec);
        return generator.generateKey();
    }
}
