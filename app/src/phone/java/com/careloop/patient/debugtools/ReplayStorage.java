package com.careloop.patient.debugtools;

import java.io.File;

/**
 * The demo replay's files on the phone: how much room they take, and deleting one patient's or all of them. The
 * folder holds the manifest, each patient's day files (and part files of a download that stopped), and the live
 * feed. Pure Java, so the unit tests cover it.
 */
public final class ReplayStorage {
    private ReplayStorage() {}

    /** Bytes of one patient's day files and part files on the phone. */
    public static long patientBytes(File dir, ReplayFormat.Patient p) {
        long sum = 0;
        for (ReplayFormat.DayFile d : p.days) {
            File f = ReplayDownloader.localFile(dir, d);
            sum += f.length() + new File(f.getPath() + ".part").length();
        }
        return sum;
    }

    /** Bytes of everything in the folder. */
    public static long totalBytes(File dir) {
        if (dir == null || !dir.exists()) return 0;
        if (dir.isFile()) return dir.length();
        long sum = 0;
        File[] kids = dir.listFiles();
        if (kids != null) for (File k : kids) sum += totalBytes(k);
        return sum;
    }

    /** Deletes one patient's day files and part files. Returns the bytes freed. */
    public static long deletePatient(File dir, ReplayFormat.Patient p) {
        long freed = 0;
        for (ReplayFormat.DayFile d : p.days) {
            File f = ReplayDownloader.localFile(dir, d);
            for (File x : new File[]{f, new File(f.getPath() + ".part")}) {
                long n = x.length();
                if (x.exists() && x.delete()) freed += n;
            }
        }
        return freed;
    }

    /** Deletes the whole folder: the manifest, every day file and the feed. Returns the bytes freed. */
    public static long deleteAll(File dir) {
        long before = totalBytes(dir);
        deleteTree(dir);
        return before - totalBytes(dir);
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        if (f.exists() && !f.delete()) f.deleteOnExit();
    }

    /**
     * True when the replay must stop before a delete: the files of the patient playing ({@code replayingId}, null when
     * none plays) are going, or all files are ({@code targetId} null).
     */
    public static boolean mustStop(String replayingId, String targetId) {
        return replayingId != null && (targetId == null || targetId.equals(replayingId));
    }

    /** "95 MB", "1.2 GB", "640 KB". */
    public static String size(long bytes) {
        if (bytes >= 1L << 30) return String.format(java.util.Locale.US, "%.1f GB", bytes / (double) (1L << 30));
        if (bytes >= 10L << 20) return String.format(java.util.Locale.US, "%d MB", Math.round(bytes / (double) (1L << 20)));
        if (bytes >= 1L << 20) return String.format(java.util.Locale.US, "%.1f MB", bytes / (double) (1L << 20));
        return String.format(java.util.Locale.US, "%d KB", Math.round(bytes / 1024.0));
    }
}
