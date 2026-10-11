package com.careloop.patient.health;

import android.health.connect.HealthConnectException;
import android.os.Looper;
import android.os.OutcomeReceiver;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class HcAwait {
    private HcAwait() {}

    public interface Call<T> {
        void start(Executor executor, OutcomeReceiver<T, HealthConnectException> receiver);
    }

    public static <T> T await(Call<T> call, long timeoutSeconds) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw new IllegalStateException("Health Connect calls must not run on the main thread");
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        try {
            call.start(Runnable::run, new OutcomeReceiver<T, HealthConnectException>() {
                @Override public void onResult(T result) { future.complete(result); }
                @Override public void onError(HealthConnectException error) { future.completeExceptionally(error); }
            });
            return future.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (SecurityException e) {
            throw new HealthReadException(HealthReadException.NO_PERMISSION, e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            int code = HealthReadException.UNKNOWN;
            if (cause instanceof HealthConnectException) {
                code = ((HealthConnectException) cause).getErrorCode();
                if (code == HealthConnectException.ERROR_SECURITY) code = HealthReadException.NO_PERMISSION;
            }
            throw new HealthReadException(code, cause);
        } catch (TimeoutException e) {
            throw new HealthReadException(HealthReadException.TIMEOUT, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HealthReadException(HealthReadException.INTERRUPTED, e);
        }
    }
}
