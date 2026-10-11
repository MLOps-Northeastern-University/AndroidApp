package com.careloop.patient.net;

import java.io.IOException;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Moves one HTTP exchange. HttpTransport talks to the real API; FakeServer answers in-process. */
public interface Transport {
    Response send(Request request) throws IOException;

    final class Request {
        public final String method;
        public final String path;                  // starts with /v1, may hold a query string
        public final Map<String, String> headers;
        public final byte[] body;                  // null for GET

        public Request(String method, String path, Map<String, String> headers, byte[] body) {
            this.method = method;
            this.path = path;
            this.headers = Collections.unmodifiableMap(new TreeMap<>(headers));
            this.body = body;
        }

        public String header(String name) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey().equalsIgnoreCase(name)) return e.getValue();
            }
            return null;
        }
    }

    final class Response {
        public final int status;
        public final Map<String, String> headers;  // names in lower case
        public final byte[] body;

        public Response(int status, Map<String, String> headers, byte[] body) {
            this.status = status;
            Map<String, String> h = new TreeMap<>();
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey() != null) h.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
            }
            this.headers = Collections.unmodifiableMap(h);
            this.body = body == null ? new byte[0] : body;
        }

        public String header(String name) { return headers.get(name.toLowerCase(Locale.ROOT)); }
    }
}
