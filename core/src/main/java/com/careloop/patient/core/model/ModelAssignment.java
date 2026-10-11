package com.careloop.patient.core.model;

import com.careloop.patient.core.json.Js;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One entry of GET /v1/me/models (endpoint 14): the model version this phone should run for a pack. */
public final class ModelAssignment {

    public static final class TestCase {
        public final float[] inputs;
        public final float[] expected;
        public final double tolerance;

        public TestCase(float[] inputs, float[] expected, double tolerance) {
            this.inputs = inputs;
            this.expected = expected;
            this.tolerance = tolerance;
        }
    }

    public final String packId;
    public final String family;
    public final String modelId;
    public final int version;
    public final String file;              // API path of the .tflite file
    public final String sha256;            // lowercase hex
    public final long sizeBytes;
    public final int featureSpecVersion;
    public final String minAppVersion;
    public final List<String> inputs;      // names, in the model's input order
    public final String outputName;
    public final double nudgeAbove;
    public final List<TestCase> testCases;
    public final String json;              // the entry as received, kept with the downloaded file

    public ModelAssignment(String packId, String family, String modelId, int version, String file, String sha256,
                           long sizeBytes, int featureSpecVersion, String minAppVersion, List<String> inputs,
                           String outputName, double nudgeAbove, List<TestCase> testCases, String json) {
        this.packId = packId;
        this.family = family;
        this.modelId = modelId;
        this.version = version;
        this.file = file;
        this.sha256 = sha256 == null ? "" : sha256.toLowerCase(java.util.Locale.ROOT);
        this.sizeBytes = sizeBytes;
        this.featureSpecVersion = featureSpecVersion;
        this.minAppVersion = minAppVersion;
        this.inputs = Collections.unmodifiableList(new ArrayList<>(inputs));
        this.outputName = outputName;
        this.nudgeAbove = nudgeAbove;
        this.testCases = Collections.unmodifiableList(new ArrayList<>(testCases));
        this.json = json;
    }

    public static ModelAssignment parse(JSONObject o) {
        JSONObject out = Js.obj(o, "output");
        List<TestCase> cases = new ArrayList<>();
        JSONArray ta = Js.arr(o, "test_cases");
        for (int i = 0; i < ta.length(); i++) {
            JSONObject c = ta.optJSONObject(i);
            cases.add(new TestCase(floats(Js.arr(c, "inputs")), floats(Js.arr(c, "expected")),
                    Js.num(c, "tolerance") == null ? 0.01 : Js.num(c, "tolerance")));
        }
        Double size = Js.num(o, "size_bytes");
        Double nudge = Js.num(out, "nudge_above");
        return new ModelAssignment(Js.str(o, "pack_id"), Js.str(o, "family"), Js.str(o, "model_id"),
                Js.integer(o, "version", 0), Js.str(o, "file"), Js.str(o, "sha256"), size == null ? -1 : size.longValue(),
                Js.integer(o, "feature_spec_version", 0), Js.str(o, "min_app_version"), Js.strings(o, "inputs"),
                Js.str(out, "name"), nudge == null ? 1.0 : nudge, cases, o.toString());
    }

    public static List<ModelAssignment> parseList(JSONObject o) {
        List<ModelAssignment> out = new ArrayList<>();
        JSONArray a = Js.arr(o, "models");
        for (int i = 0; i < a.length(); i++) out.add(parse(a.optJSONObject(i)));
        return Collections.unmodifiableList(out);
    }

    static float[] floats(JSONArray a) {
        float[] f = new float[a.length()];
        for (int i = 0; i < a.length(); i++) f[i] = (float) a.optDouble(i);
        return f;
    }
}
