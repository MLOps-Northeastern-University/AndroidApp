package com.careloop.patient.wear;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The watch's own AES-256-GCM key in its Android Keystore, for the chunks waiting for the phone (the phone's
 * VaultCipher, on the watch). Destroying it at the end makes any file left behind unreadable. Blob: a 12-byte IV,
 * then the ciphertext with its 16-byte tag.
 */
final class Sealed {
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "careloop_watch_queue";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private Sealed() {}

    static synchronized byte[] seal(byte[] plain) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance(TRANSFORMATION);
        c.init(Cipher.ENCRYPT_MODE, key(true));
        byte[] iv = c.getIV();
        byte[] ct = c.doFinal(plain);
        byte[] out = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, out, 0, iv.length);
        System.arraycopy(ct, 0, out, iv.length, ct.length);
        return out;
    }

    static byte[] open(byte[] blob) throws GeneralSecurityException {
        if (blob == null || blob.length <= IV_BYTES) throw new GeneralSecurityException("bad blob");
        Cipher c = Cipher.getInstance(TRANSFORMATION);
        c.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(TAG_BITS, blob, 0, IV_BYTES));
        return c.doFinal(blob, IV_BYTES, blob.length - IV_BYTES);
    }

    static synchronized void destroy() throws GeneralSecurityException {
        KeyStore ks = keyStore();
        if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS);
    }

    private static SecretKey key(boolean create) throws GeneralSecurityException {
        KeyStore ks = keyStore();
        if (!ks.containsAlias(ALIAS)) {
            if (!create) throw new GeneralSecurityException("no key");
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
            kg.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build());
            return kg.generateKey();
        }
        Key k = ks.getKey(ALIAS, null);
        if (!(k instanceof SecretKey)) throw new GeneralSecurityException("not a secret key");
        return (SecretKey) k;
    }

    private static KeyStore keyStore() throws GeneralSecurityException {
        try {
            KeyStore ks = KeyStore.getInstance(KEYSTORE);
            ks.load(null);
            return ks;
        } catch (IOException e) {
            throw new GeneralSecurityException(e);
        }
    }
}
