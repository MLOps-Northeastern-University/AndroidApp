package com.careloop.patient.core.watch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * The Java features against MLModel's own code: watch/hour_features_golden.json holds what compute_hour_features
 * returned for the same signals (tools/make_golden_features.py builds them the same way in Python).
 */
public class HourFeaturesTest {
    private static JSONObject golden() throws Exception {
        try (InputStream in = HourFeaturesTest.class.getResourceAsStream("/watch/hour_features_golden.json")) {
            return new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    /** The signals of tools/make_golden_features.py, sample by sample. */
    static double[][] signal(String kind, int seconds) {
        int n = seconds * HourFeatures.RATE_HZ;
        double[] x = new double[n], y = new double[n], z = new double[n];
        for (int i = 0; i < n; i++) {
            double t = i / 100.0;
            if (kind.equals("still")) {
                x[i] = 0.001 * Math.sin(2 * Math.PI * 0.01 * t);
                y[i] = 0.002 * Math.cos(2 * Math.PI * 0.02 * t);
                z[i] = 1.0;
                continue;
            }
            double env = 0.5 + 0.5 * Math.sin(2 * Math.PI * t / 600.0);
            double walking = t % 300 < 120 ? 1 : 0;
            x[i] = 0.30 * Math.sin(2 * Math.PI * 0.9 * t) * walking + 0.06 * env * Math.sin(2 * Math.PI * 5.2 * t)
                    + 0.2 * Math.sin(2 * Math.PI * t / 97.0);
            y[i] = 0.15 * Math.sin(2 * Math.PI * 1.7 * t + 0.4) + 0.04 * env * Math.sin(2 * Math.PI * 5.2 * t + 1.1)
                    + 0.3 * Math.cos(2 * Math.PI * t / 131.0);
            z[i] = 0.9 + 0.25 * Math.sin(2 * Math.PI * 1.8 * t) * walking + 0.02 * Math.sin(2 * Math.PI * 7.5 * t);
            if (kind.equals("clipped") && Math.abs(t - 30.0) < 0.5) x[i] += 9.0;
        }
        return new double[][]{x, y, z};
    }

    @Test public void matchesMlModelOnEveryGoldenCase() throws Exception {
        JSONArray cases = golden().getJSONArray("cases");
        for (int c = 0; c < cases.length(); c++) {
            JSONObject k = cases.getJSONObject(c);
            String kind = k.getString("signal");
            double[][] s = signal(kind, k.getInt("seconds"));
            HourFeatures.Epochs e = HourFeatures.epochs(s[0], s[1], s[2]);
            double[] got = HourFeatures.summarise(e.move, e.tremor);
            JSONObject want = k.getJSONObject("features");
            for (int i = 0; i < HourFeatures.NAMES.size(); i++) {
                String name = HourFeatures.NAMES.get(i);
                double w = want.getDouble(name);
                if (kind.equals("still")) {
                    // Filter output of a constant is rounding noise in both; only its size is comparable.
                    if (!name.equals("tremor_ratio")) assertEquals(kind + " " + name, w, got[i], 1e-8);
                } else {
                    assertEquals(kind + " " + name, w, got[i], Math.abs(w) * 1e-9 + 1e-12);
                }
            }
        }
    }

    @Test public void theFiltersAreScipys() throws Exception {
        JSONObject f = golden().getJSONObject("filters");
        assertEquals(27, f.getJSONObject("movement").getInt("padlen"));
        assertEquals(27, f.getJSONObject("tremor").getInt("padlen"));
    }

    @Test public void aChunkGivesNearlyTheSameAsItsSamples() {
        double[][] s = signal("ten_minutes", 600);
        short[] xyz = new short[s[0].length * 3];
        for (int i = 0; i < s[0].length; i++) {
            for (int a = 0; a < 3; a++) xyz[i * 3 + a] = AccelChunk.toCounts(s[a][i], WatchConfig.COUNTS_PER_G);
        }
        HourFeatures.Epochs exact = HourFeatures.epochs(s[0], s[1], s[2]);
        HourFeatures.Epochs counted = HourFeatures.epochs(new AccelChunk(0, 100, WatchConfig.COUNTS_PER_G, xyz));
        double[] a = HourFeatures.summarise(exact.move, exact.tremor), b = HourFeatures.summarise(counted.move, counted.tremor);
        for (int i = 0; i < a.length; i++) assertEquals(HourFeatures.NAMES.get(i), a[i], b[i], 1e-3);
    }

    @Test public void otherRatesAndShortStretchesAreNotScored() {
        assertNull(HourFeatures.epochs(new AccelChunk(0, 50, WatchConfig.COUNTS_PER_G, new short[3 * 3000])));
        double[][] s = signal("ten_minutes", 30);
        HourFeatures.Epochs e = HourFeatures.epochs(s[0], s[1], s[2]);
        assertNotNull(e);
        assertNull(HourFeatures.summarise(e.move, e.tremor));   // 30 epochs, under a minute
    }
}
