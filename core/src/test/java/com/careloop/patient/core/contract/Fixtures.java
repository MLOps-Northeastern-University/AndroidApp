package com.careloop.patient.core.contract;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.TreeSet;

/** Loads the contract example bodies and compares JSON by meaning (182 equals 182.0, key order ignored). */
public final class Fixtures {
    private Fixtures() {}

    public static JSONObject load(String name) {
        try (InputStream in = Fixtures.class.getResourceAsStream("/contract/" + name)) {
            if (in == null) throw new IllegalStateException("missing fixture " + name);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void assertSameJson(Object expected, Object actual) {
        assertSameJson("$", expected, actual);
    }

    private static void assertSameJson(String path, Object e, Object a) {
        if (e == JSONObject.NULL || e == null) {
            assertTrue(path + " should be null, was " + a, a == JSONObject.NULL || a == null);
        } else if (e instanceof JSONObject) {
            assertTrue(path + " should be an object, was " + a, a instanceof JSONObject);
            JSONObject eo = (JSONObject) e;
            JSONObject ao = (JSONObject) a;
            assertEquals(path + " keys", keys(eo), keys(ao));
            for (String k : keys(eo)) assertSameJson(path + "." + k, eo.opt(k), ao.opt(k));
        } else if (e instanceof JSONArray) {
            assertTrue(path + " should be an array, was " + a, a instanceof JSONArray);
            JSONArray ea = (JSONArray) e;
            JSONArray aa = (JSONArray) a;
            assertEquals(path + " length", ea.length(), aa.length());
            for (int i = 0; i < ea.length(); i++) assertSameJson(path + "[" + i + "]", ea.opt(i), aa.opt(i));
        } else if (e instanceof Number) {
            if (!(a instanceof Number)) fail(path + " should be a number, was " + a);
            assertEquals(path, ((Number) e).doubleValue(), ((Number) a).doubleValue(), 1e-9);
        } else {
            assertEquals(path, e, a);
        }
    }

    private static TreeSet<String> keys(JSONObject o) {
        TreeSet<String> out = new TreeSet<>();
        Iterator<String> it = o.keys();
        while (it.hasNext()) out.add(it.next());
        return out;
    }
}
