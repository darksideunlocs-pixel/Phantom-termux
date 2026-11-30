package com.termux.phantom.security;

import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.nio.ByteBuffer;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Android Keystore-backed AES-256-GCM vault primitive.
 *
 * Call {@link #newEncryptCipher()} or {@link #newDecryptCipher(byte[])} and pass
 * the returned Cipher to BiometricPrompt.CryptoObject. Only use the Cipher after
 * the prompt reports successful authentication. The serialized format is:
 * 12-byte GCM IV followed by ciphertext and the 128-bit authentication tag.
 */
public final class BiometricVault {
    private static final String KEY_ALIAS = "phantom.private-vault.aes256.v1";
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final int IV_LENGTH = 12;
    private static final int TAG_LENGTH_BITS = 128;
    private static final int KEY_SIZE_BITS = 256;

    private BiometricVault() {}

    public static Cipher newEncryptCipher() throws Exception {
        SecretKey key = getOrCreateKey();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        return cipher;
    }

    public static Cipher newDecryptCipher(byte[] sealed) throws Exception {
        if (sealed == null || sealed.length <= IV_LENGTH) {
            throw new IllegalArgumentException("Invalid vault payload");
        }
        byte[] iv = new byte[IV_LENGTH];
        System.arraycopy(sealed, 0, iv, 0, IV_LENGTH);
        SecretKey key = getOrCreateKey();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
        return cipher;
    }

    /** Serialize ciphertext after a successful authenticated encryption operation. */
    public static byte[] seal(Cipher authenticatedCipher, byte[] plaintext) throws Exception {
        byte[] iv = authenticatedCipher.getIV();
        if (iv == null || iv.length != IV_LENGTH) {
            throw new IllegalStateException("Unexpected AES-GCM IV");
        }
        byte[] encrypted = authenticatedCipher.doFinal(plaintext);
        ByteBuffer output = ByteBuffer.allocate(iv.length + encrypted.length);
        output.put(iv);
        output.put(encrypted);
        return output.array();
    }

    /** Decrypt only with the Cipher that completed the BiometricPrompt operation. */
    public static byte[] open(Cipher authenticatedCipher, byte[] sealed) throws Exception {
        if (sealed == null || sealed.length <= IV_LENGTH) {
            throw new IllegalArgumentException("Invalid vault payload");
        }
        byte[] iv = new byte[IV_LENGTH];
        System.arraycopy(sealed, 0, iv, 0, IV_LENGTH);
        if (!java.util.Arrays.equals(iv, authenticatedCipher.getIV())) {
            throw new IllegalArgumentException("Vault IV does not match authenticated Cipher");
        }
        byte[] encrypted = new byte[sealed.length - IV_LENGTH];
        System.arraycopy(sealed, IV_LENGTH, encrypted, 0, encrypted.length);
        return authenticatedCipher.doFinal(encrypted);
    }

    /** Delete the local Keystore key. This does not decrypt or recover existing vault data. */
    public static void deleteKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            keyStore.deleteEntry(KEY_ALIAS);
        }
    }

    private static SecretKey getOrCreateKey() throws Exception {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            throw new UnsupportedOperationException("Biometric vault requires Android 6.0 or later");
        }
        KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            return (SecretKey) keyStore.getKey(KEY_ALIAS, null);
        }

        KeyGenerator generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        KeyGenParameterSpec.Builder spec = new KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(KEY_SIZE_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(true);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            spec.setUserAuthenticationParameters(
                0, KeyProperties.AUTH_BIOMETRIC_STRONG);
        } else {
            // -1 means authentication is required for every cryptographic operation.
            spec.setUserAuthenticationValidityDurationSeconds(-1);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                spec.setInvalidatedByBiometricEnrollment(true);
            }
        }
        generator.init(spec.build());
        return generator.generateKey();
    }
}
