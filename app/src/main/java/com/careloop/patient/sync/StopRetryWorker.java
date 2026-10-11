package com.careloop.patient.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.careloop.patient.Config;
import com.careloop.patient.crypto.TokenStore;
import com.careloop.patient.net.ApiException;
import com.careloop.patient.net.ApiProvider;

/** The one extra try of POST /v1/me/stop-sharing after the first call failed. The token is deleted after it. */
public final class StopRetryWorker extends Worker {
    public StopRetryWorker(@NonNull Context ctx, @NonNull WorkerParameters params) { super(ctx, params); }

    @NonNull
    @Override
    public Result doWork() {
        Context app = getApplicationContext();
        String token = TokenStore.stopRetryToken(app);
        if (token != null) {
            try {
                ApiProvider.get(app).stopSharing(token);
                Log.i(Config.TAG, "stop sharing sent on retry");
            } catch (ApiException e) {
                Log.w(Config.TAG, "stop sharing retry failed: " + e.brief());
            }
        }
        TokenStore.clearStopRetry(app);
        return Result.success();
    }
}
