package com.termux.phantom.security;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import static org.junit.Assert.*;

public class VaultBackupCryptoTest {
    private static final char[] PASSWORD = "a-long-owner-backup-passphrase".toCharArray();
    private static final byte[] PLAINTEXT = "private vault backup contents".getBytes(StandardCharsets.UTF_8);

    @Test public void roundTripWithCorrectPassphrase() throws Exception {
        byte[] backup = VaultBackupCrypto.encrypt(PASSWORD.clone(), PLAINTEXT);
        assertArrayEquals(PLAINTEXT, VaultBackupCrypto.decrypt(PASSWORD.clone(), backup));
    }

    @Test public void wrongPassphraseIsRejected() throws Exception {
        byte[] backup = VaultBackupCrypto.encrypt(PASSWORD.clone(), PLAINTEXT);
        try {
            VaultBackupCrypto.decrypt("a-different-long-passphrase".toCharArray(), backup);
            fail("Wrong passphrase must fail authentication");
        } catch (javax.crypto.AEADBadTagException expected) {
            // Expected: GCM authentication rejects wrong passphrases.
        }
    }

    @Test public void tamperingIsRejected() throws Exception {
        byte[] backup = VaultBackupCrypto.encrypt(PASSWORD.clone(), PLAINTEXT);
        backup[backup.length - 1] ^= 1;
        try {
            VaultBackupCrypto.decrypt(PASSWORD.clone(), backup);
            fail("Tampered backup must fail authentication");
        } catch (javax.crypto.AEADBadTagException expected) {
            // Expected: GCM authentication rejects modified ciphertext.
        }
    }

    @Test public void weakPassphraseIsRejected() throws Exception {
        try {
            VaultBackupCrypto.encrypt("short".toCharArray(), PLAINTEXT);
            fail("Short passphrase must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("12 characters"));
        }
    }

    @Test public void malformedAndOversizedBackupsAreRejected() throws Exception {
        try {
            VaultBackupCrypto.decrypt(PASSWORD.clone(), new byte[32]);
            fail("Malformed backup must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("backup"));
        }
        byte[] oversized = new byte[VaultBackupCrypto.MAX_BACKUP_BYTES + 1];
        try {
            VaultBackupCrypto.decrypt(PASSWORD.clone(), oversized);
            fail("Oversized backup must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("backup"));
        }
    }

    @Test public void backupUsesFreshSaltAndIv() throws Exception {
        byte[] first = VaultBackupCrypto.encrypt(PASSWORD.clone(), PLAINTEXT);
        byte[] second = VaultBackupCrypto.encrypt(PASSWORD.clone(), PLAINTEXT);
        assertFalse(Arrays.equals(Arrays.copyOfRange(first, 16, 44),
                                  Arrays.copyOfRange(second, 16, 44)));
    }
}
