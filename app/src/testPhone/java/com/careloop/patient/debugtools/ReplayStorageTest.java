package com.careloop.patient.debugtools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

/** The room the demo files take, and deleting one patient's or all of them, and when a delete must wait. */
public class ReplayStorageTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static List<ReplayFormat.Patient> manifest() throws Exception {
        JSONArray ps = new JSONArray();
        for (String id : new String[]{"COPS-6", "COPS-41"}) {
            ps.put(new JSONObject().put("id", id).put("days", new JSONArray()
                    .put(new JSONObject().put("day", 1).put("file", "days/" + id + "-day1.bin").put("bytes", 100).put("sha256", "x"))
                    .put(new JSONObject().put("day", 2).put("file", "days/" + id + "-day2.bin").put("bytes", 200).put("sha256", "y"))));
        }
        return ReplayFormat.parseManifest(new JSONObject().put("format", "CRP1").put("patients", ps));
    }

    private static void write(File f, int bytes) throws Exception {
        Files.write(f.toPath(), new byte[bytes]);
    }

    @Test public void countsEachPatientsFilesAndTheWholeFolder() throws Exception {
        File dir = tmp.getRoot();
        List<ReplayFormat.Patient> ps = manifest();
        ReplayFormat.Patient a = ps.get(0), b = ps.get(1);
        write(new File(dir, "manifest.json"), 50);
        write(ReplayDownloader.localFile(dir, a.days.get(0)), 100);
        write(ReplayDownloader.localFile(dir, a.days.get(1)), 200);
        write(new File(ReplayDownloader.localFile(dir, b.days.get(0)).getPath() + ".part"), 40);   // a download that stopped
        write(new File(dir, "feed.json"), 10);
        assertEquals(300, ReplayStorage.patientBytes(dir, a));
        assertEquals(40, ReplayStorage.patientBytes(dir, b));
        assertEquals(400, ReplayStorage.totalBytes(dir));
        assertEquals(0, ReplayStorage.totalBytes(new File(dir, "nothing")));
    }

    @Test public void deletingOnePatientLeavesTheOthers() throws Exception {
        File dir = tmp.getRoot();
        List<ReplayFormat.Patient> ps = manifest();
        ReplayFormat.Patient a = ps.get(0), b = ps.get(1);
        write(new File(dir, "manifest.json"), 50);
        write(ReplayDownloader.localFile(dir, a.days.get(0)), 100);
        write(new File(ReplayDownloader.localFile(dir, a.days.get(1)).getPath() + ".part"), 70);
        write(ReplayDownloader.localFile(dir, b.days.get(0)), 100);
        assertEquals(170, ReplayStorage.deletePatient(dir, a));
        assertEquals(0, ReplayStorage.patientBytes(dir, a));
        assertEquals(100, ReplayStorage.patientBytes(dir, b));
        assertTrue(new File(dir, "manifest.json").exists());
        assertEquals(0, ReplayStorage.deletePatient(dir, a));   // again: nothing left
    }

    @Test public void deletingAllEmptiesTheFolder() throws Exception {
        File dir = new File(tmp.getRoot(), "replay");
        assertTrue(dir.mkdirs());
        ReplayFormat.Patient a = manifest().get(0);
        write(new File(dir, "manifest.json"), 50);
        write(ReplayDownloader.localFile(dir, a.days.get(0)), 100);
        write(new File(dir, "feed.json"), 10);
        assertEquals(160, ReplayStorage.deleteAll(dir));
        assertFalse(dir.exists());
        assertEquals(0, ReplayStorage.totalBytes(dir));
        assertEquals(0, ReplayStorage.deleteAll(dir));
    }

    @Test public void theReplayStopsBeforeItsOwnFilesGo() {
        assertFalse(ReplayStorage.mustStop(null, "COPS-6"));        // nothing plays
        assertFalse(ReplayStorage.mustStop(null, null));
        assertFalse(ReplayStorage.mustStop("COPS-41", "COPS-6"));   // another patient's files
        assertTrue(ReplayStorage.mustStop("COPS-6", "COPS-6"));
        assertTrue(ReplayStorage.mustStop("COPS-6", null));         // delete all
    }

    @Test public void theDialogsSayWhatHappens() {
        assertEquals("COPS-41 is playing. Stop it and start COPS-50?", DemoPresets.switchQuestion("COPS-41", "COPS-50"));
        assertTrue(DemoPresets.deleteAllMessage("COPS-41").startsWith("Stops the replay of COPS-41"));
        assertTrue(DemoPresets.deleteAllMessage(null).contains("stays there"));
    }

    @Test public void sizesReadPlainly() {
        assertEquals("640 KB", ReplayStorage.size(640 * 1024));
        assertEquals("1.5 MB", ReplayStorage.size(3 << 19));
        assertEquals("95 MB", ReplayStorage.size(95L << 20));
        assertEquals("1.2 GB", ReplayStorage.size((long) (1.2 * (1L << 30))));
    }
}
