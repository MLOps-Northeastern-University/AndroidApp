package com.careloop.patient.net;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The real HTTP transport against a local server: what it sends, and how it reads 200, 204, 304, and error
 * bodies. (PATCH is left out: the desktop JDK refuses it, Android allows it.)
 */
public class HttpTransportTest {
    private ServerSocket server;
    private Thread loop;
    private HttpTransport transport;
    private final AtomicReference<String> lastMethod = new AtomicReference<>();
    private final AtomicReference<String> lastPath = new AtomicReference<>();
    private final AtomicReference<String> lastAuth = new AtomicReference<>();
    private final AtomicReference<byte[]> lastBody = new AtomicReference<>();

    /** A tiny HTTP/1.1 server: one request per connection, canned answers by path. */
    @Before public void start() throws IOException {
        server = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
        loop = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept()) {
                    serve(s);
                } catch (IOException e) {
                    return;
                }
            }
        });
        loop.start();
        transport = new HttpTransport("http://127.0.0.1:" + server.getLocalPort() + "/");
    }

    @After public void stop() throws IOException { server.close(); }

    private void serve(Socket s) throws IOException {
        InputStream in = s.getInputStream();
        String requestLine = line(in);
        Map<String, String> h = new HashMap<>();
        for (String l = line(in); !l.isEmpty(); l = line(in)) {
            int c = l.indexOf(':');
            h.put(l.substring(0, c).trim().toLowerCase(java.util.Locale.ROOT), l.substring(c + 1).trim());
        }
        int n = h.containsKey("content-length") ? Integer.parseInt(h.get("content-length")) : 0;
        byte[] body = new byte[n];
        for (int off = 0; off < n; ) off += in.read(body, off, n - off);
        String[] parts = requestLine.split(" ");
        lastMethod.set(parts[0]);
        lastPath.set(parts[1]);
        lastAuth.set(h.get("authorization"));
        lastBody.set(body);
        String path = parts[1].split("\\?")[0];
        String status, extra = "", out = "";
        if (path.equals("/v1/me/care-plan")) {
            if ("\"7\"".equals(h.get("if-none-match"))) {
                status = "304 Not Modified";
            } else {
                status = "200 OK";
                out = "{\"version\":7}";
            }
            extra = "ETag: \"7\"\r\n";
        } else if (path.equals("/v1/me/push-token")) {
            status = "204 No Content";
        } else {
            status = "429 Too Many Requests";
            extra = "Retry-After: 30\r\n";
            out = "{\"error\":{\"code\":\"RATE_LIMITED\",\"message\":\"slow down\"}}";
        }
        byte[] payload = out.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + status + "\r\n" + extra + "Content-Type: application/json\r\nConnection: close\r\n"
                + (status.startsWith("204") || status.startsWith("304") ? "" : "Content-Length: " + payload.length + "\r\n") + "\r\n";
        OutputStream os = s.getOutputStream();
        os.write(head.getBytes(StandardCharsets.US_ASCII));
        os.write(payload);
        os.flush();
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) != -1 && c != '\n') if (c != '\r') sb.append((char) c);
        return sb.toString();
    }

    private static Map<String, String> headers(String... kv) {
        Map<String, String> h = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) h.put(kv[i], kv[i + 1]);
        return h;
    }

    @Test public void getWithEtagReads200Then304() throws IOException {
        Transport.Response r = transport.send(new Transport.Request("GET", "/v1/me/care-plan",
                headers("Authorization", "Bearer t0k"), null));
        assertEquals(200, r.status);
        assertEquals("{\"version\":7}", new String(r.body, StandardCharsets.UTF_8));
        assertEquals("\"7\"", r.header("etag"));   // header names are case-insensitive
        assertEquals("Bearer t0k", lastAuth.get());
        r = transport.send(new Transport.Request("GET", "/v1/me/care-plan", headers("If-None-Match", "\"7\""), null));
        assertEquals(304, r.status);
        assertEquals(0, r.body.length);
    }

    @Test public void postSendsTheBodyAndReads204() throws IOException {
        byte[] body = "{\"fcm_token\":\"x\",\"platform\":\"android\"}".getBytes(StandardCharsets.UTF_8);
        Transport.Response r = transport.send(new Transport.Request("POST", "/v1/me/push-token",
                headers("Content-Type", "application/json"), body));
        assertEquals(204, r.status);
        assertEquals("POST", lastMethod.get());
        assertEquals("/v1/me/push-token", lastPath.get());   // no double slash from the base URL
        assertArrayEquals(body, lastBody.get());
    }

    @Test public void errorBodyAndRetryAfterAreRead() throws IOException {
        Transport.Response r = transport.send(new Transport.Request("GET", "/v1/me/messages?after=msg_1", headers(), null));
        assertEquals(429, r.status);
        assertEquals("30", r.header("Retry-After"));
        assertEquals("/v1/me/messages?after=msg_1", lastPath.get());
        assertEquals("{\"error\":{\"code\":\"RATE_LIMITED\",\"message\":\"slow down\"}}",
                new String(r.body, StandardCharsets.UTF_8));
        assertNull(lastAuth.get());
    }
}
