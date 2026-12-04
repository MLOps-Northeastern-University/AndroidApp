package com.careloop.patient.debugtools;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Locale;

/**
 * Debug and staging builds only: downloads the demo patients' replay files from a public folder (the team's bucket, or
 * a laptop folder served over http for a test) into the app's own storage. No sign-in and no patient data go out: it
 * only reads public files, so it does not use the API's transport. Each day file is checked against the manifest's
 * size and sha256; a file already there and valid is skipped, and a part file is resumed when the server allows ranges.
 */
public final class ReplayDownloader {
    static final String MANIFEST = "manifest.json";
    private static final int CONNECT_MS = 15_000, READ_MS = 30_000;

    /** Bytes so far of the files to download, for a progress line. */
    public interface Progress { void update(int file, int files, long done, long total); }

    private ReplayDownloader() {}

    /** The base URL with one trailing slash. */
    static String base(String url) {
        String u = url.trim();
        return u.endsWith("/") ? u : u + "/";
    }

    /** Downloads manifest.json into {@code dir} and returns its patients. Blocking. */
    public static List<ReplayFormat.Patient> fetchManifest(File dir, String baseUrl) throws IOException, JSONException {
        byte[] body = get(base(baseUrl) + MANIFEST);
        List<ReplayFormat.Patient> patients = ReplayFormat.parseManifest(new JSONObject(new String(body, StandardCharsets.UTF_8)));
        mkdirs(dir);
        File part = new File(dir, MANIFEST + ".part");
        try (OutputStream os = new FileOutputStream(part)) {
            os.write(body);
        }
        if (!part.renameTo(new File(dir, MANIFEST))) throw new IOException("manifest not saved");
        return patients;
    }

    /** The manifest downloaded last, or null. */
    public static List<ReplayFormat.Patient> cachedManifest(File dir) {
        File f = new File(dir, MANIFEST);
        if (!f.exists()) return null;
        try (InputStream in = new FileInputStream(f)) {
            return ReplayFormat.parseManifest(new JSONObject(new String(readAll(in), StandardCharsets.UTF_8)));
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    /** Where a day file is kept: its name in the manifest, flattened. */
    public static File localFile(File dir, ReplayFormat.DayFile d) {
        String name = d.file.replace('/', '_').replace('\\', '_');
        if (name.startsWith(".")) name = "_" + name;
        return new File(dir, name);
    }

    /** All day files are there with their sizes (a quick check; the sha256 was checked when each was downloaded). */
    public static boolean isDownloaded(File dir, ReplayFormat.Patient p) {
        for (ReplayFormat.DayFile d : p.days) {
            File f = localFile(dir, d);
            if (!f.exists() || f.length() != d.bytes) return false;
        }
        return !p.days.isEmpty();
    }

    /** Downloads every day file of the patient that is missing or not valid. Blocking. */
    public static void download(File dir, String baseUrl, ReplayFormat.Patient p, Progress progress) throws IOException {
        mkdirs(dir);
        long total = p.totalBytes(), done = 0;
        int i = 0;
        for (ReplayFormat.DayFile d : p.days) {
            i++;
            File f = localFile(dir, d);
            if (!(f.exists() && f.length() == d.bytes && d.sha256.equalsIgnoreCase(sha256(f)))) {
                fetch(base(baseUrl) + d.file, f, d, i, p.days.size(), done, total, progress);
            }
            done += d.bytes;
            progress.update(i, p.days.size(), done, total);
        }
    }

    /** One day file into its part file (resumed when possible), checked, then moved into place. */
    private static void fetch(String url, File f, ReplayFormat.DayFile d, int file, int files, long before, long total,
                              Progress progress) throws IOException {
        File part = new File(f.getPath() + ".part");
        if (part.exists() && part.length() >= d.bytes) part.delete();
        long have = part.exists() ? part.length() : 0;
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(CONNECT_MS);
            c.setReadTimeout(READ_MS);
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            int code = c.getResponseCode();
            boolean append = have > 0 && code == HttpURLConnection.HTTP_PARTIAL;
            if (code != HttpURLConnection.HTTP_OK && !append) throw new IOException("HTTP " + code + " for " + d.file);
            if (!append) have = 0;   // the server sent the whole file
            try (InputStream in = c.getInputStream(); OutputStream os = new FileOutputStream(part, append)) {
                byte[] buf = new byte[1 << 16];
                int k;
                long lastReport = 0;
                while ((k = in.read(buf)) > 0) {
                    os.write(buf, 0, k);
                    have += k;
                    if (have > d.bytes) throw new IOException(d.file + " is bigger than the manifest says");
                    if (have - lastReport >= 1 << 20) {
                        lastReport = have;
                        progress.update(file, files, before + have, total);
                    }
                }
            }
        } finally {
            c.disconnect();
        }
        if (part.length() != d.bytes || !d.sha256.equalsIgnoreCase(sha256(part))) {
            part.delete();
            throw new IOException(d.file + " does not match the manifest (size or sha256); try again");
        }
        if (f.exists()) f.delete();
        if (!part.renameTo(f)) throw new IOException(d.file + " not saved");
    }

    private static byte[] get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(CONNECT_MS);
            c.setReadTimeout(READ_MS);
            int code = c.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code + " for " + MANIFEST);
            try (InputStream in = c.getInputStream()) {
                return readAll(in);
            }
        } finally {
            c.disconnect();
        }
    }

    static String sha256(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[1 << 16];
            int k;
            while ((k = in.read(buf)) > 0) md.update(buf, 0, k);
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1 << 14];
        int k;
        while ((k = in.read(buf)) > 0) out.write(buf, 0, k);
        return out.toByteArray();
    }

    private static void mkdirs(File dir) throws IOException {
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("folder not made");
    }
}
