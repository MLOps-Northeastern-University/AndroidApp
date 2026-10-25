package com.careloop.patient.core.json;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Small helpers for the contract JSON: null-safe reads and the contract's time formats. */
public final class Js {
    private Js() {}

    /** The string value, or null when the key is missing or JSON null. */
    public static String str(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return null;
        return o.optString(key, null);
    }

    public static int integer(JSONObject o, String key, int fallback) {
        if (o == null || !o.has(key) || o.isNull(key)) return fallback;
        return o.optInt(key, fallback);
    }

    public static Double num(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return null;
        double d = o.optDouble(key, Double.NaN);
        return Double.isNaN(d) ? null : d;
    }

    public static boolean bool(JSONObject o, String key, boolean fallback) {
        if (o == null || !o.has(key) || o.isNull(key)) return fallback;
        return o.optBoolean(key, fallback);
    }

    public static JSONObject obj(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return null;
        return o.optJSONObject(key);
    }

    public static JSONArray arr(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return new JSONArray();
        JSONArray a = o.optJSONArray(key);
        return a == null ? new JSONArray() : a;
    }

    public static List<String> strings(JSONObject o, String key) {
        JSONArray a = arr(o, key);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            if (!a.isNull(i)) out.add(a.optString(i));
        }
        return Collections.unmodifiableList(out);
    }

    /** Accepts the contract's UTC form ("2026-11-14T13:05:00Z") and any ISO offset form. */
    public static Instant instant(String s) {
        if (s == null || s.isEmpty()) return null;
        if (s.endsWith("Z")) return Instant.parse(s);
        return OffsetDateTime.parse(s).toInstant();
    }

    public static Instant instant(JSONObject o, String key) {
        return instant(str(o, key));
    }

    public static LocalDate date(JSONObject o, String key) {
        String s = str(o, key);
        return s == null ? null : LocalDate.parse(s);
    }

    public static LocalTime time(String s) {
        return s == null ? null : LocalTime.parse(s);
    }

    /** The contract's instant format: UTC, ISO 8601, whole seconds, for example 2026-11-14T13:05:00Z. */
    public static String iso(Instant t) {
        return t == null ? null : t.truncatedTo(ChronoUnit.SECONDS).toString();
    }

    /** "HH:mm", the contract's dose and check-in time format. */
    public static String hhmm(LocalTime t) {
        return String.format(java.util.Locale.ROOT, "%02d:%02d", t.getHour(), t.getMinute());
    }

    /**
     * The value as JSON text with object keys sorted, so the same content always gives the same text (org.json
     * keeps no key order). Used to derive versions the Backend does not send.
     */
    public static String canonical(Object v) {
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            List<String> keys = new ArrayList<>();
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) keys.add(it.next());   // keySet() is not on Android
            Collections.sort(keys);
            StringBuilder sb = new StringBuilder("{");
            for (String k : keys) {
                if (sb.length() > 1) sb.append(',');
                sb.append(JSONObject.quote(k)).append(':').append(canonical(o.opt(k)));
            }
            return sb.append('}').toString();
        }
        if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < a.length(); i++) {
                if (i > 0) sb.append(',');
                sb.append(canonical(a.opt(i)));
            }
            return sb.append(']').toString();
        }
        if (v == null || v == JSONObject.NULL) return "null";
        if (v instanceof String) return JSONObject.quote((String) v);
        return String.valueOf(v);
    }

    /** A version number for content that has none: the same content always gives the same positive number. */
    public static int contentVersion(Object v) {
        return canonical(v).hashCode() & 0x7fffffff;
    }

    /** Puts the value, or JSON null when it is null. */
    public static void putNullable(JSONObject o, String key, Object value) throws JSONException {
        o.put(key, value == null ? JSONObject.NULL : value);
    }

    /** Puts the value only when it is not null (for keys the contract leaves out when absent). */
    public static void putIfPresent(JSONObject o, String key, Object value) throws JSONException {
        if (value != null) o.put(key, value);
    }
}
