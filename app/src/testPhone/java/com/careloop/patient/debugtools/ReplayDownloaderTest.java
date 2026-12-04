package com.careloop.patient.debugtools;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** The replay download from a tiny local server: checked, skipped when already there, resumed with a range. */
public class ReplayDownloaderTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private ServerSocket server;
    private final Map<String, byte[]> files = new HashMap<>();
    private final AtomicInteger dayRequests = new AtomicInteger();
    private volatile String lastRange;

    @Before public void start() throws IOException {
        server = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
        Thread loop = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept()) {
                    serve(s);
                } catch (IOException e) {
                    return;
                }
            }
        });
        loop.setDaemon(true);
        loop.start();
    }

    @After public void stop() throws IOException { server.close(); }

    private void serve(Socket s) throws IOException {
        InputStream in = s.getInputStream();
        String path = line(in).split(" ")[1].substring(1);
        String range = null;
        for (String l = line(in); !l.isEmpty(); l = line(in)) {
            if (l.toLowerCase(java.util.Locale.ROOT).startsWith("range:")) range = l.substring(6).trim();
        }
        if (path.startsWith("days/")) {
            dayRequests.incrementAndGet();
            lastRange = range;
        }
        byte[] body = files.get(path);
        OutputStream out = s.getOutputStream();
        if (body == null) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            return;
        }
        String status = "200 OK";
        if (range != null && range.startsWith("bytes=")) {
            int from = Integer.parseInt(range.substring(6, range.indexOf('-')));
            body = java.util.Arrays.copyOfRange(body, from, body.length);
            status = "206 Partial Content";
        }
        out.write(("HTTP/1.1 " + status + "\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int c = in.read(); c >= 0 && c != '\n'; c = in.read()) if (c != '\r') sb.append((char) c);
        return sb.toString();
    }

    private String base() { return "http://127.0.0.1:" + server.getLocalPort(); }   // no trailing slash on purpose

    private static String sha(byte[] b) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    /** One patient with one day file, served; the manifest says what {@code claimed} is. */
    private ReplayFormat.Patient serve(byte[] day, byte[] claimed) throws Exception {
        files.put("days/COPS-6-day1.bin", day);
        JSONObject m = new JSONObject().put("format", "CRP1").put("patients", new JSONArray().put(new JSONObject()
                .put("id", "COPS-6").put("days", new JSONArray().put(new JSONObject().put("day", 1)
                        .put("file", "days/COPS-6-day1.bin").put("bytes", claimed.length).put("sha256", sha(claimed))))));
        files.put("manifest.json", m.toString().getBytes(StandardCharsets.UTF_8));
        List<ReplayFormat.Patient> ps = ReplayDownloader.fetchManifest(tmp.getRoot(), base());
        return ps.get(0);
    }

    @Test public void downloadsChecksAndSkipsAFileAlreadyThere() throws Exception {
        byte[] day = ReplayFormatTest.dayFile(50, new long[][]{{0, 5000}});
        ReplayFormat.Patient p = serve(day, day);
        assertEquals(1, ReplayDownloader.cachedManifest(tmp.getRoot()).size());
        assertFalse(ReplayDownloader.isDownloaded(tmp.getRoot(), p));
        long[] last = {0};
        ReplayDownloader.download(tmp.getRoot(), base(), p, (f, n, done, total) -> last[0] = done);
        assertEquals(day.length, last[0]);
        assertTrue(ReplayDownloader.isDownloaded(tmp.getRoot(), p));
        File local = ReplayDownloader.localFile(tmp.getRoot(), p.days.get(0));
        assertEquals("days_COPS-6-day1.bin", local.getName());
        assertArrayEquals(day, Files.readAllBytes(local.toPath()));
        ReplayDownloader.download(tmp.getRoot(), base(), p, (f, n, done, total) -> {});
        assertEquals(1, dayRequests.get());   // the second time it was there and valid
    }

    @Test public void aPartFileIsResumed() throws Exception {
        byte[] day = ReplayFormatTest.dayFile(50, new long[][]{{0, 5000}});
        ReplayFormat.Patient p = serve(day, day);
        File local = ReplayDownloader.localFile(tmp.getRoot(), p.days.get(0));
        Files.write(new File(local.getPath() + ".part").toPath(), java.util.Arrays.copyOf(day, 1000));
        ReplayDownloader.download(tmp.getRoot(), base(), p, (f, n, done, total) -> {});
        assertEquals("bytes=1000-", lastRange);
        assertArrayEquals(day, Files.readAllBytes(local.toPath()));
    }

    @Test public void aFileThatDoesNotMatchTheManifestIsRefused() throws Exception {
        byte[] day = ReplayFormatTest.dayFile(50, new long[][]{{0, 5000}});
        byte[] other = day.clone();
        other[other.length - 1] ^= 1;
        ReplayFormat.Patient p = serve(other, day);
        try {
            ReplayDownloader.download(tmp.getRoot(), base(), p, (f, n, done, total) -> {});
            fail("a damaged file must be refused");
        } catch (IOException expected) {
            // good
        }
        File local = ReplayDownloader.localFile(tmp.getRoot(), p.days.get(0));
        assertFalse(local.exists());
        assertFalse(new File(local.getPath() + ".part").exists());
        assertFalse(ReplayDownloader.isDownloaded(tmp.getRoot(), p));
    }
}
