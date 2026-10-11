package com.careloop.patient.core.pack;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The packs the demo server sends (app/src/main/assets/demo/packs): every safety rule parses, since a rule
 * that does not parse never fires, and every question is a type the app can ask.
 */
public class DemoPacksTest {
    private static File[] packs() {
        File dir = new File("../app/src/main/assets/demo/packs");
        File[] files = dir.listFiles((d, n) -> n.endsWith(".json"));
        assertNotNull("demo packs folder", files);
        assertTrue(files.length > 0);
        return files;
    }

    @Test public void everySafetyRuleParsesAndEveryQuestionIsSupported() throws Exception {
        for (File f : packs()) {
            Pack p = Pack.parse(new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)));
            assertFalse(f.getName() + " has rules", p.safetyRules.isEmpty());
            for (SafetyRule r : p.safetyRules) {
                assertTrue(f.getName() + " " + r.id + ": " + r.when, SafetyRuleEvaluator.isValid(r.when));
            }
            for (Question q : p.questions) assertTrue(f.getName() + " " + q.id, q.isSupported());
            assertNotNull(f.getName() + " asks daily", p.askTime);
        }
    }
}
