package com.careloop.patient.core.model;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Locale;

/** The checks a downloaded model must pass before the phone uses it. */
public final class ModelChecks {
    private ModelChecks() {}

    public static final String SHA_MISMATCH = "SHA_MISMATCH";
    public static final String LOAD_FAILED = "LOAD_FAILED";
    public static final String TEST_CASE_FAILED = "TEST_CASE_FAILED";
    public static final String UNSUPPORTED_FEATURE_SPEC = "UNSUPPORTED_FEATURE_SPEC";

    /** Runs one inference. Implemented on the phone with LiteRT, and in tests with a plain function. */
    public interface Runner {
        float[] run(float[] inputs) throws Exception;
    }

    public static String sha256Hex(InputStream in) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** -1 when every test case passes within its tolerance, otherwise the index of the first one that fails. */
    public static int firstFailingTestCase(Runner runner, List<ModelAssignment.TestCase> cases) {
        for (int i = 0; i < cases.size(); i++) {
            ModelAssignment.TestCase c = cases.get(i);
            float[] out;
            try {
                out = runner.run(c.inputs);
            } catch (Exception e) {
                return i;
            }
            if (out == null || out.length < c.expected.length) return i;
            for (int j = 0; j < c.expected.length; j++) {
                if (Float.isNaN(out[j]) || Math.abs(out[j] - c.expected[j]) > c.tolerance + 1e-6) return i;
            }
        }
        return -1;
    }
}
