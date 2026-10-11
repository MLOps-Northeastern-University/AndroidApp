package com.careloop.patient.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.careloop.patient.Prefs;
import com.careloop.patient.core.model.ModelChecks;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.data.ModelRow;
import com.careloop.patient.privacy.Cleanup;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * A model that crashes the process inside native code cannot be caught. LoadGuard leaves the model id on disk
 * before each load; on the next start that version is marked failed and the previous one is active again.
 */
@RunWith(AndroidJUnit4.class)
public class LoadGuardTest {
    private Context app;

    @Before public void clean() {
        app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        Cleanup.run(app, Prefs.FORGOT_CODE);
    }

    @After public void tearDown() { Cleanup.run(app, Prefs.FORGOT_CODE); }

    private ModelRow row(String id, String status, File file) {
        ModelRow r = new ModelRow();
        r.modelId = id;
        r.packId = "diabetes_t2";
        r.status = status;
        r.filePath = file.getAbsolutePath();
        return r;
    }

    @Test public void aCrashDuringLoadFailsThatVersionAndRestoresThePrevious() throws IOException {
        LocalStore store = LocalStore.get(app);
        File dir = new File(app.getFilesDir(), "models");
        assertTrue(dir.exists() || dir.mkdirs());
        File v1 = new File(dir, "v1.tflite"), v2 = new File(dir, "v2.tflite");
        for (File f : new File[] {v1, v2}) try (FileOutputStream os = new FileOutputStream(f)) { os.write(1); }
        store.dao().putModel(row("v1", ModelRow.PREVIOUS, v1));
        store.dao().putModel(row("v2", ModelRow.ACTIVE, v2));

        LoadGuard.begin(app, "v2");   // ... and the process dies inside native code

        assertTrue(LoadGuard.recover(app, store));
        ModelRow bad = store.dao().model("v2");
        assertEquals(ModelRow.FAILED, bad.status);
        assertEquals(ModelChecks.LOAD_FAILED, bad.reason);
        assertFalse("the bad file is deleted", v2.exists());
        assertEquals("v1", store.dao().modelWithStatus("diabetes_t2", ModelRow.ACTIVE).modelId);
        assertTrue("a failed report waits to be sent", store.state("model_status_pending").contains("LOAD_FAILED"));
        assertFalse("nothing left to recover", LoadGuard.recover(app, store));
    }
}
