package com.careloop.patient.crypto;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import com.careloop.patient.Config;

import java.nio.charset.StandardCharsets;

/**
 * The patient token from enroll, stored encrypted with the vault key. It is shown once by the API and
 * never logged. Destroying the vault key makes the stored token unreadable.
 */
@SuppressLint("ApplySharedPref")   // commit(): the token must be on disk before the next step
public final class TokenStore {
    private static final String FILE = "careloop_token";
    private static final String K_TOKEN = "token_ct";
    private static final String K_STOP_TOKEN = "stop_token_ct";

    private TokenStore() {}

    private static SharedPreferences sp(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static void save(Context ctx, String token) {
        VaultCipher.createKeyIfMissing();
        byte[] ct = VaultCipher.encrypt(token.getBytes(StandardCharsets.UTF_8));
        sp(ctx).edit().putString(K_TOKEN, Base64.encodeToString(ct, Base64.NO_WRAP)).commit();
    }

    /** Null when there is no token or the vault key is gone. */
    /**
     * True when no token can ever be read again: none was saved, or the vault key is gone. False when only
     * this read failed (the Keystore busy after a restart), so callers retry instead of signing the patient out.
     */
    public static boolean goneForGood(Context ctx) {
        return sp(ctx).getString(K_TOKEN, null) == null || VaultCipher.keyGone();
    }

    public static String get(Context ctx) {
        String s = sp(ctx).getString(K_TOKEN, null);
        if (s == null || !VaultCipher.keyExists()) return null;
        try {
            return new String(VaultCipher.decrypt(Base64.decode(s, Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (VaultException e) {
            return null;
        }
    }

    /**
     * Keeps a copy of the token under its own key so a failed Stop sharing call can be tried once more
     * after the vault is destroyed. Cleared after that one try.
     */
    public static void keepForStopRetry(Context ctx, String token) {
        VaultCipher.createKeyIfMissing(Config.STOP_KEY_ALIAS);
        byte[] ct = VaultCipher.encrypt(Config.STOP_KEY_ALIAS, token.getBytes(StandardCharsets.UTF_8));
        sp(ctx).edit().putString(K_STOP_TOKEN, Base64.encodeToString(ct, Base64.NO_WRAP)).commit();
    }

    public static String stopRetryToken(Context ctx) {
        String s = sp(ctx).getString(K_STOP_TOKEN, null);
        if (s == null || !VaultCipher.keyExists(Config.STOP_KEY_ALIAS)) return null;
        try {
            return new String(VaultCipher.decrypt(Config.STOP_KEY_ALIAS, Base64.decode(s, Base64.NO_WRAP)),
                    StandardCharsets.UTF_8);
        } catch (VaultException e) {
            return null;
        }
    }

    public static void clearStopRetry(Context ctx) {
        sp(ctx).edit().remove(K_STOP_TOKEN).commit();
        try {
            VaultCipher.destroyKey(Config.STOP_KEY_ALIAS);
        } catch (VaultException ignored) {
            // Already gone.
        }
    }

    /** Removes the stored token. The ciphertext is also unreadable once the vault key is destroyed. */
    public static void clear(Context ctx) {
        sp(ctx).edit().remove(K_TOKEN).commit();
    }
}
