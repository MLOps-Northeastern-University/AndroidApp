package com.careloop.patient.core.watch;

/**
 * Turns the phone's axes into the model's: X along the arm toward the fingers, Y across the wrist, Z out of the
 * sensor face. One 3x3 matrix, {@link #PHONE_BACK_OF_HAND}, holds the whole mapping for a phone strapped to the back
 * of the hand, screen out, top edge toward the fingers. It must be a proper rotation (orthonormal, determinant +1):
 * a matrix with determinant -1 is a mirror, which is the other wrist, and the server already mirrors left hands.
 * Change a sign only together with another one. The phone never mirrors.
 *
 * With the phone's x to the right and y up the screen, X = phone y and Z = phone z leave Y = Z x X = -phone x.
 * The signs here are the first guess; the orientation check on the phone (debug and staging) sets the final ones.
 */
public final class AxisRemap {
    /** Rows are model X, Y, Z; columns are phone x, y, z. */
    public static final double[][] PHONE_BACK_OF_HAND = {
            {0, 1, 0},
            {-1, 0, 0},
            {0, 0, 1},
    };

    /**
     * A stopgap for the server's per-bout "turned round" test (X mean above 0 g flips X and Y): a constant added to
     * model X, which the pipeline's per-window mean removal then drops from the signal. It falsifies raw gravity, so
     * it is a test-patient-only switch, off unless asked for.
     */
    public static final double STOPGAP_BIAS_X_G = -1.0;

    public static final AxisRemap PHONE = new AxisRemap(PHONE_BACK_OF_HAND);

    private final double[][] m;

    /** @throws IllegalArgumentException when the matrix is not 3x3, not orthonormal, or has determinant -1 (a mirror) */
    public AxisRemap(double[][] rows) {
        if (rows == null || rows.length != 3) throw new IllegalArgumentException("not 3x3");
        m = new double[3][3];
        for (int r = 0; r < 3; r++) {
            if (rows[r] == null || rows[r].length != 3) throw new IllegalArgumentException("not 3x3");
            System.arraycopy(rows[r], 0, m[r], 0, 3);
        }
        for (int a = 0; a < 3; a++) {
            for (int b = a; b < 3; b++) {
                double dot = m[a][0] * m[b][0] + m[a][1] * m[b][1] + m[a][2] * m[b][2];
                if (Math.abs(dot - (a == b ? 1 : 0)) > 1e-9) throw new IllegalArgumentException("not orthonormal");
            }
        }
        if (Math.abs(determinant(m) - 1) > 1e-9) throw new IllegalArgumentException("a mirror, not a rotation");
    }

    public static double determinant(double[][] a) {
        return a[0][0] * (a[1][1] * a[2][2] - a[1][2] * a[2][1])
                - a[0][1] * (a[1][0] * a[2][2] - a[1][2] * a[2][0])
                + a[0][2] * (a[1][0] * a[2][1] - a[1][1] * a[2][0]);
    }

    public double determinant() { return determinant(m); }

    /** The phone's vector to the model's, into {@code out} (no allocation: it runs for every sensor event). */
    public void apply(double x, double y, double z, double[] out) {
        out[0] = m[0][0] * x + m[0][1] * y + m[0][2] * z;
        out[1] = m[1][0] * x + m[1][1] * y + m[1][2] * z;
        out[2] = m[2][0] * x + m[2][1] * y + m[2][2] * z;
    }

    public double[] apply(double x, double y, double z) {
        double[] out = new double[3];
        apply(x, y, z, out);
        return out;
    }

    /** The matrix as text, for the screen and the report. */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        String[] names = {"X", "Y", "Z"}, phone = {"x", "y", "z"};
        for (int r = 0; r < 3; r++) {
            sb.append(names[r]).append(" =");
            for (int c = 0; c < 3; c++) {
                if (m[r][c] != 0) sb.append(m[r][c] < 0 ? " -" : " +").append(phone[c]);
            }
            if (r < 2) sb.append(",  ");
        }
        return sb.toString();
    }
}
