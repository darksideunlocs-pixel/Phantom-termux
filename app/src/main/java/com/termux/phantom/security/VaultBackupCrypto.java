package com.termux.phantom.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Portable, passphrase-protected backup envelope for the biometric vault.
 *
 * This format is independent of Android Keystore, so a backup can be restored
 * after reinstalling the app or replacing the phone. The local vault remains
 * protected by its device-bound biometric key; this envelope is only for
 * explicit owner-controlled export/import.
 */
public final class VaultBackupCrypto {
    private static final byte[] MAGIC = "PHVLTB01".getBytes(StandardCharsets.US_ASCII);
    private static final int VERSION = 1;
    private static final int SALT_BYTES = 16;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BITS = 256;
    private static final int HEADER_BYTES = MAGIC.length + 4 + 4 + SALT_BYTES + IV_BYTES;
    private static final int DEFAULT_ITERATIONS = 310_000;
    private static final int MIN_ITERATIONS = 100_000;
    private static final int MAX_ITERATIONS = 1_000_000;
    public static final int MAX_PLAINTEXT_BYTES = 16 * 1024 * 1024;
    public static final int MAX_BACKUP_BYTES = MAX_PLAINTEXT_BYTES + HEADER_BYTES + 16;
    public static final int MIN_PASSPHRASE_CHARS = 12;

    private VaultBackupCrypto() {}

    public static byte[] encrypt(char[] passphrase, byte[] plaintext) throws Exception {
        validatePassphrase(passphrase);
        if (plaintext == null || plaintext.length > MAX_PLAINTEXT_BYTES) {
            throw new IllegalArgumentException("Vault backup plaintext is missing or too large");
        }

        byte[] salt = new byte[SALT_BYTES];
        byte[] iv = new byte[IV_BYTES];
        new SecureRandom().nextBytes(salt);
        new SecureRandom().nextBytes(iv);

        ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES);
        header.put(MAGIC).putInt(VERSION).putInt(DEFAULT_ITERATIONS).put(salt).put(iv);
        byte[] headerBytes = header.array();
        byte[] key = deriveKey(passphrase, salt, DEFAULT_ITERATIONS);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(headerBytes);
            byte[] ciphertext = cipher.doFinal(plaintext);
            ByteBuffer output = ByteBuffer.allocate(headerBytes.length + ciphertext.length);
            output.put(headerBytes).put(ciphertext);
            Arrays.fill(ciphertext, (byte) 0);
            return output.array();
        } finally {
            Arrays.fill(key, (byte) 0);
            Arrays.fill(salt, (byte) 0);
            Arrays.fill(iv, (byte) 0);
        }
    }

    public static byte[] decrypt(char[] passphrase, byte[] backup) throws Exception {
        validatePassphrase(passphrase);
        if (backup == null || backup.length < HEADER_BYTES + 16 ||
            backup.length > MAX_BACKUP_BYTES) {
            throw new IllegalArgumentException("Invalid or oversized PHANTOM vault backup");
        }

        ByteBuffer input = ByteBuffer.wrap(backup);
        byte[] magic = new byte[MAGIC.length];
        input.get(magic);
        if (!Arrays.equals(MAGIC, magic)) {
            throw new IllegalArgumentException("Not a PHANTOM vault backup");
        }
        int version = input.getInt();
        int iterations = input.getInt();
        if (version != VERSION) {
            throw new IllegalArgumentException("Unsupported PHANTOM vault backup version");
        }
        if (iterations < MIN_ITERATIONS || iterations > MAX_ITERATIONS) {
            throw new IllegalArgumentException("Unsafe backup key-derivation cost");
        }
        byte[] salt = new byte[SALT_BYTES];
        byte[] iv = new byte[IV_BYTES];
        input.get(salt);
        input.get(iv);
        byte[] header = Arrays.copyOf(backup, HEADER_BYTES);
        byte[] ciphertext = new byte[input.remaining()];
        input.get(ciphertext);
        byte[] key = deriveKey(passphrase, salt, iterations);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(header);
            return cipher.doFinal(ciphertext);
        } finally {
            Arrays.fill(key, (byte) 0);
            Arrays.fill(salt, (byte) 0);
            Arrays.fill(iv, (byte) 0);
            Arrays.fill(ciphertext, (byte) 0);
            Arrays.fill(header, (byte) 0);
        }
    }

    private static byte[] deriveKey(char[] passphrase, byte[] salt, int iterations) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(passphrase, salt, iterations, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private static void validatePassphrase(char[] passphrase) {
        if (passphrase == null || passphrase.length < MIN_PASSPHRASE_CHARS) {
            throw new IllegalArgumentException(
                "Use a backup passphrase with at least " + MIN_PASSPHRASE_CHARS + " characters");
        }
    }
}
