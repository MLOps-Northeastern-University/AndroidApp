package com.careloop.patient.net;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * HttpTransport on Android's own HTTP stack, to a server on the device (127.0.0.1, which the debug network
 * config allows over plain HTTP): PATCH, which the profile edit uses, goes through with its body.
 */
@RunWith(AndroidJUnit4.class)
public class HttpOnDeviceTest {
    private ServerSocket server;
    private final AtomicReference<String> method = new AtomicReference<>();
    private final AtomicReference<byte[]> body = new AtomicReference<>();

    @Before public void start() throws IOException {
        server = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
        new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept()) {
                    InputStream in = s.getInputStream();
                    String request = line(in);
                    Map<String, String> h = new HashMap<>();
                    for (String l = line(in); !l.isEmpty(); l = line(in)) {
                        int c = l.indexOf(':');
                        h.put(l.substring(0, c).trim().toLowerCase(Locale.ROOT), l.substring(c + 1).trim());
                    }
                    int n = h.containsKey("content-length") ? Integer.parseInt(h.get("content-length")) : 0;
                    byte[] b = new byte[n];
                    for (int off = 0; off < n; ) off += in.read(b, off, n - off);
                    method.set(request.split(" ")[0]);
                    body.set(b);
                    byte[] out = "{\"patient\":{},\"version\":8}".getBytes(StandardCharsets.UTF_8);
                    OutputStream os = s.getOutputStream();
                    os.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: " + out.length
                            + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    os.write(out);
                    os.flush();
                } catch (IOException e) {
                    return;
                }
            }
        }).start();
    }

    @After public void stop() throws IOException { server.close(); }

    private static String line(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) != -1 && c != '\n') if (c != '\r') sb.append((char) c);
        return sb.toString();
    }

    @Test public void patchWorksOnAndroid() throws IOException {
        HttpTransport t = new HttpTransport("http://127.0.0.1:" + server.getLocalPort());
        byte[] sent = "{\"phone\":\"(617) 555-0199\"}".getBytes(StandardCharsets.UTF_8);
        Transport.Response r = t.send(new Transport.Request("PATCH", "/v1/me/profile",
                Collections.singletonMap("Content-Type", "application/json"), sent));
        assertEquals(200, r.status);
        assertEquals("PATCH", method.get());
        assertArrayEquals(sent, body.get());
    }
}
