package com.careloop.patient.net;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.BuildConfig;
import com.careloop.patient.Config;
import com.careloop.patient.crypto.TokenStore;
import com.careloop.patient.push.PushSetup;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GetTokenResult;

import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Who the phone is to the API. The Backend checks a Firebase ID token on every call, so the app signs in to
 * Firebase anonymously before enroll: the patient makes no account, and the code from the clinic stays the only
 * proof. The token store keeps, sealed with the vault key, which Firebase user enrolled. Each call gets a fresh ID
 * token for that user; they last an hour and Firebase renews them. The demo server hands out its own tokens, and
 * the token store keeps that token itself.
 *
 * Dev sign-in (debug builds with -PcareloopDevAuth=true, the http API mode, and no Firebase config): the phone
 * makes up "dev-<random uuid>" and sends it as the token, which a local Backend with DEV_AUTH on accepts. The token
 * store keeps that token itself, as for the demo server.
 *
 * Blocking: never call it on the main thread.
 */
public final class PatientAuth {
    private static final long WAIT_SECONDS = 30;

    private PatientAuth() {}

    /** True when the phone signs in with a made-up "dev-" token instead of Firebase. Never in release builds. */
    static boolean devAuth() {
        // Push does not change how the patient signs in: a laptop build can have both.
        return BuildConfig.DEV_AUTH && !ApiProvider.isFake();
    }

    /** Before enroll: signs in (or keeps the sign-in there is) and returns the ID token to send with the code. */
    public static String signIn(Context ctx) throws ApiException {
        Context app = ctx.getApplicationContext();
        if (ApiProvider.isFake()) return ApiProvider.fake(app).signInAnonymously();
        if (devAuth()) return "dev-" + UUID.randomUUID();
        if (!PushSetup.isConfigured()) throw new ApiException(ApiException.NO_RESPONSE, null, "firebase not set up", -1);
        try {
            FirebaseAuth auth = FirebaseAuth.getInstance();
            FirebaseUser user = auth.getCurrentUser();
            if (user == null) user = Tasks.await(auth.signInAnonymously(), WAIT_SECONDS, TimeUnit.SECONDS).getUser();
            String token = user == null ? null : idToken(user, false);
            if (token == null) throw new ApiException(ApiException.NO_RESPONSE, null, "no id token", -1);
            return token;
        } catch (ExecutionException | TimeoutException | InterruptedException | RuntimeException e) {
            Log.w(Config.TAG, "sign-in failed: " + e.getClass().getSimpleName());
            throw new ApiException(ApiException.NO_RESPONSE, null, "sign-in failed", -1);
        }
    }

    /** After a successful enroll: remembers who enrolled. {@code idToken} is the token enroll was sent with. */
    public static void enrolled(Context ctx, String idToken) {
        Context app = ctx.getApplicationContext();
        if (ApiProvider.isFake() || devAuth()) {
            TokenStore.save(app, idToken);
            return;
        }
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) throw new IllegalStateException("signed out during enroll");
        TokenStore.save(app, user.getUid());
    }

    /** The ID token for the next call, or null when there is none now. {@link #goneForGood} says if one can come. */
    public static String token(Context ctx) {
        Context app = ctx.getApplicationContext();
        String saved = TokenStore.get(app);
        if (saved == null || ApiProvider.isFake() || devAuth()) return saved;
        FirebaseUser user = enrolledUser(saved);
        if (user == null) return null;
        try {
            return idToken(user, false);
        } catch (ExecutionException | TimeoutException | InterruptedException | RuntimeException e) {
            return null;   // no network for the renewal: the sync tries again
        }
    }

    /**
     * True when no token can ever come again: none was saved, the vault key is gone, or the Firebase sign-in
     * that enrolled is gone. False when only this read failed, so callers retry instead of signing out.
     */
    public static boolean goneForGood(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (TokenStore.goneForGood(app)) return true;
        if (ApiProvider.isFake() || devAuth()) return false;
        String saved = TokenStore.get(app);
        return saved != null && enrolledUser(saved) == null;
    }

    /** After a 401: a token Firebase makes now, in case the one sent ran out. Null when none can be made. */
    static String refreshed(Context ctx) {
        String saved = TokenStore.get(ctx.getApplicationContext());
        FirebaseUser user = saved == null ? null : enrolledUser(saved);
        if (user == null) return null;
        try {
            return idToken(user, true);
        } catch (ExecutionException | TimeoutException | InterruptedException | RuntimeException e) {
            return null;
        }
    }

    /**
     * At clean-up: deletes the anonymous Firebase user, so no token for it can be made again, and signs out. Without
     * a network the delete fails; the sign-out still removes the user from the phone.
     */
    public static void signOut(Context ctx) {
        if (ApiProvider.isFake() || !PushSetup.isConfigured()) return;
        try {
            FirebaseAuth auth = FirebaseAuth.getInstance();
            FirebaseUser user = auth.getCurrentUser();
            if (user != null) {
                try {
                    Tasks.await(user.delete(), 10, TimeUnit.SECONDS);
                } catch (ExecutionException | TimeoutException | InterruptedException e) {
                    Log.w(Config.TAG, "firebase user not deleted: " + e.getClass().getSimpleName());
                }
            }
            auth.signOut();
        } catch (RuntimeException e) {
            Log.w(Config.TAG, "sign-out failed: " + e.getClass().getSimpleName());
        }
    }

    /** The signed-in Firebase user when it is the one that enrolled. */
    private static FirebaseUser enrolledUser(String uid) {
        if (!PushSetup.isConfigured()) return null;
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user != null && uid.equals(user.getUid()) ? user : null;
    }

    private static String idToken(FirebaseUser user, boolean forceRefresh)
            throws ExecutionException, TimeoutException, InterruptedException {
        GetTokenResult r = Tasks.await(user.getIdToken(forceRefresh), WAIT_SECONDS, TimeUnit.SECONDS);
        return r.getToken();
    }
}
