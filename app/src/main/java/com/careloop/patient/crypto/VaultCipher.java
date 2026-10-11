package com.careloop.patient.crypto;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import com.careloop.patient.Config;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * One AES-256-GCM key in Android Keystore protects every health value stored on the phone.
 * Deleting the key (crypto-shred) makes all stored ciphertext permanently unreadable.
 * Blob format: 12-byte IV followed by ciphertext with 16-byte tag.
 */
public final class VaultCipher {
    private VaultCipher() {}

    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    public static synchronized void createKeyIfMissing() {
        try {
            KeyStore ks = keyStore();
            if (ks.containsAlias(Config.VAULT_KEY_ALIAS)) return;
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
            kg.init(new KeyGenParameterSpec.Builder(Config.VAULT_KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build());
            kg.generateKey();
        } catch (GeneralSecurityException | IOException e) {
            throw new VaultException("key creation failed", e);
        }
    }

    public static synchronized boolean keyExists() {
        try {
            return keyStore().containsAlias(Config.VAULT_KEY_ALIAS);
        } catch (GeneralSecurityException | IOException e) {
            return false;
        }
    }

    public static byte[] encrypt(byte[] plain) {
        try {
            Cipher c = Cipher.getInstance(TRANSFORMATION);
            c.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(plain);
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return out;
        } catch (GeneralSecurityException e) {
            throw new VaultException("encrypt failed", e);
        }
    }

    public static byte[] decrypt(byte[] blob) {
        if (blob == null || blob.length <= IV_BYTES) throw new VaultException("bad blob", null);
        try {
            Cipher c = Cipher.getInstance(TRANSFORMATION);
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(TAG_BITS, blob, 0, IV_BYTES));
            return c.doFinal(blob, IV_BYTES, blob.length - IV_BYTES);
        } catch (GeneralSecurityException e) {
            throw new VaultException("decrypt failed", e);
        }
    }

    /** Crypto-shred. After this, nothing encrypted by this app can be read again. */
    public static synchronized void destroyKey() {
        try {
            KeyStore ks = keyStore();
            if (ks.containsAlias(Config.VAULT_KEY_ALIAS)) ks.deleteEntry(Config.VAULT_KEY_ALIAS);
        } catch (GeneralSecurityException | IOException e) {
            throw new VaultException("key delete failed", e);
        }
    }

    private static SecretKey key() throws GeneralSecurityException {
        try {
            Key k = keyStore().getKey(Config.VAULT_KEY_ALIAS, null);
            if (!(k instanceof SecretKey)) throw new VaultShreddedException();
            return (SecretKey) k;
        } catch (IOException e) {
            throw new GeneralSecurityException(e);
        }
    }

    private static KeyStore keyStore() throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance(KEYSTORE);
        ks.load(null);
        return ks;
    }
}
