package com.careloop.patient.widget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.CareLoopApp;

/** Home screen widget. All work happens in WidgetUpdater, off the main thread. */
public class RecoveryWidgetProvider extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        refresh(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int appWidgetId, Bundle newOptions) {
        refresh(context);
    }

    private void refresh(Context context) {
        Context app = context.getApplicationContext();
        PendingResult pending = goAsync();
        CareLoopApp.io(() -> {
            try {
                WidgetUpdater.updateAll(app);
            } catch (RuntimeException e) {
                Log.w(Config.TAG, "widget update failed: " + e.getClass().getSimpleName());
            } finally {
                pending.finish();
            }
        });
    }
}
