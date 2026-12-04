package com.careloop.patient;

import android.app.Application;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.lifecycle.MutableLiveData;

import com.careloop.patient.crypto.VaultShreddedException;
import com.careloop.patient.net.ApiProvider;
import com.careloop.patient.net.FakeServer;
import com.careloop.patient.notify.Notifications;
import com.careloop.patient.push.PushSetup;
import com.careloop.patient.sync.PushHandler;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.ui.care.LabPdfFragment;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CareLoopApp extends Application {

    /** Local work in order: screen loads, dose taps, check-ins, and the safety checks they run. */
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> new Thread(r, "io"));
    private static final ExecutorService DB = Executors.newSingleThreadExecutor(r -> new Thread(r, "db"));
    /**
     * Calls that wait on the network or on a running sync (which can take minutes on a bad connection). Kept
     * off IO, so a slow call never holds up the screens, a Taken tap, or the call-911 screen.
     */
    private static final ExecutorService NET = Executors.newCachedThreadPool(r -> new Thread(r, "net"));
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Bumped when local data changes in the background, so open screens can reload. */
    public static final MutableLiveData<Long> CHANGED = new MutableLiveData<>(0L);
    /** Set when monitoring ended in the background, so the open screen can switch to the ended screen. */
    public static final MutableLiveData<Boolean> ENDED = new MutableLiveData<>(false);
    /** Unread messages, for the badge on the Messages tab. */
    public static final MutableLiveData<Integer> UNREAD = new MutableLiveData<>(0);

    @Override
    public void onCreate() {
        super.onCreate();
        com.careloop.patient.ui.Appearance.apply(Prefs.get(this).theme());   // before any screen is drawn
        PushSetup.init(this);
        Notifications.createChannels(this);
        LabPdfFragment.deleteAll(this);   // a report left open when the process died
        FakeServer fake = ApiProvider.isFake() ? ApiProvider.fake(this) : null;
        if (fake != null) fake.setPushSink(type -> PushHandler.handle(this, type));
        Prefs p = Prefs.get(this);
        // An enrolled phone asks for its push token at every start: one enrolled before push was on gets one,
        // and a changed token is sent at the next sync (saveToken skips one the Backend has).
        if (p.isEnrolled() && !p.isEnded()) PushSetup.start(this);
        io(() -> com.careloop.patient.debugtools.PhoneWatch.poke(this));   // debug builds' "phone as the watch"; release: nothing
        com.careloop.patient.debugtools.DemoMode.init(this);   // debug and staging: the demo patient replay; release: nothing
        if (p.isEnrolled() && p.isOnboardingDone() && !p.isEnded()) {
            WorkScheduler.ensurePeriodic(this);   // UPDATE keeps the schedule when nothing changed
        }
    }

    public static void io(Runnable r) { IO.execute(guarded(r)); }
    public static void db(Runnable r) { DB.execute(guarded(r)); }
    public static void net(Runnable r) { NET.execute(guarded(r)); }

    /**
     * Monitoring can end while a task runs (a sync in the background, Stop sharing): the vault key is then gone
     * and nothing may be saved. Such a task is dropped instead of crashing the app, and the screen moves to
     * where it belongs.
     */
    private static Runnable guarded(Runnable r) {
        return () -> {
            try {
                r.run();
            } catch (VaultShreddedException e) {
                Log.w(Config.TAG, "task dropped: the enrollment ended while it ran");
                ENDED.postValue(true);
            }
        };
    }
    public static void main(Runnable r) { MAIN.post(r); }

    public static void notifyChanged() { CHANGED.postValue(System.currentTimeMillis()); }

    public static void notifyEnded(Context ctx) { ENDED.postValue(true); }
}
