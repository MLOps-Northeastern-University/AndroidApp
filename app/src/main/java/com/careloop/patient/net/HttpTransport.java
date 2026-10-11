package com.careloop.patient.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The only class in the app that opens a network connection, and only to the configured API. */
public final class HttpTransport implements Transport {
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final int MAX_BODY_BYTES = 8 * 1024 * 1024;

    private final String baseUrl;

    public HttpTransport(String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    @Override
    public Response send(Request r) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(baseUrl + r.path).openConnection();
        try {
            c.setConnectTimeout(CONNECT_TIMEOUT_MS);
            c.setReadTimeout(READ_TIMEOUT_MS);
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setRequestMethod(r.method);
            for (Map.Entry<String, String> h : r.headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
            if (r.body != null) {
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(r.body.length);
                try (OutputStream os = c.getOutputStream()) { os.write(r.body); }
            }
            int status = c.getResponseCode();
            InputStream is = status >= 400 ? c.getErrorStream() : (status == 204 || status == 304 ? null : c.getInputStream());
            byte[] body = is == null ? new byte[0] : readAll(is);
            Map<String, String> headers = new HashMap<>();
            for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) {
                if (e.getKey() != null && !e.getValue().isEmpty()) headers.put(e.getKey(), e.getValue().get(0));
            }
            return new Response(status, headers, body);
        } finally {
            c.disconnect();
        }
    }

    private static byte[] readAll(InputStream is) throws IOException {
        try (InputStream in = is) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                bos.write(buf, 0, n);
                if (bos.size() > MAX_BODY_BYTES) throw new IOException("response too large");
            }
            return bos.toByteArray();
        }
    }
}
