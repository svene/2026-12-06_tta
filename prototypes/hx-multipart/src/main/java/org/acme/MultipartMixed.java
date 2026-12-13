package org.acme;

import io.smallrye.mutiny.Multi;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * PROTOTYPE (throwaway, #25): a small helper that writes a multipart/mixed stream for htmx 4's hx-multipart.
 * A part is HX-* headers plus an HTML body. Three framings are compared (see {@link Framing}).
 */
public final class MultipartMixed {

    /** RFC 2046: 1-70 characters; must never start a line inside a part's HTML. */
    public static final String BOUNDARY = "hx-part-5d1c0b";
    public static final String CONTENT_TYPE = "multipart/mixed; boundary=" + BOUNDARY;
    private static final String CRLF = "\r\n";

    public record Part(Map<String, String> headers, String body) {
        /** HTML to swap, with the request's (or the envelope's) target and swap unless headers say otherwise. */
        public static Part html(String html) { return new Part(new LinkedHashMap<>(), html); }

        /** A UI event and nothing to swap: HX-Trigger with HX-Reswap: none. */
        public static Part event(String name, String jsonDetail) {
            return html("").with("HX-Trigger", "{\"" + name + "\":" + jsonDetail + "}").with("HX-Reswap", "none");
        }

        /** Keeps proxies from cutting an idle stream: a part that swaps nothing. */
        public static Part heartbeat() { return html("").with("HX-Reswap", "none"); }

        public Part with(String name, String value) {
            var h = new LinkedHashMap<>(headers);
            h.put(name, value);
            return new Part(h, body);
        }
    }

    public enum Framing {
        /** As the 2026-08 demo: "--B CRLF headers CRLF CRLF body CRLF". The parser ends a part only on the next delimiter. */
        TRAILING,
        /** As TRAILING, plus Content-Length: the parser knows where the body ends. */
        LENGTH,
        /** The delimiter right after the body: "--B" once, then per part "CRLF headers CRLF CRLF body CRLF --B"; "--" closes. */
        EAGER
    }

    public static byte[] opening(Framing f) {
        return (f == Framing.EAGER ? "--" + BOUNDARY : "").getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] frame(Framing f, Part p) {
        byte[] body = p.body().getBytes(StandardCharsets.UTF_8);
        var sb = new StringBuilder();
        if (f == Framing.EAGER) sb.append(CRLF); else sb.append("--").append(BOUNDARY).append(CRLF);
        sb.append("Content-Type: text/html; charset=UTF-8").append(CRLF);
        p.headers().forEach((k, v) -> sb.append(k).append(": ").append(v).append(CRLF));
        if (f == Framing.LENGTH) sb.append("Content-Length: ").append(body.length).append(CRLF);
        sb.append(CRLF).append(p.body()).append(CRLF);
        if (f == Framing.EAGER) sb.append("--").append(BOUNDARY);
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] closing(Framing f) {
        return ((f == Framing.EAGER ? "--" : "--" + BOUNDARY + "--") + CRLF).getBytes(StandardCharsets.UTF_8);
    }

    /** The whole response: opening, the parts merged with a heartbeat (none if null), closing when parts complete. */
    public static Multi<byte[]> stream(Framing f, Multi<Part> parts, Duration heartbeat) {
        Multi<Part> all = parts;
        if (heartbeat != null) {
            Part end = Part.html("");
            Multi<Part> beats = Multi.createFrom().ticks().every(heartbeat).map(t -> Part.heartbeat());
            // merge, and stop the heartbeat once the parts are done (takeWhile on a sentinel)
            all = Multi.createBy().merging().streams(parts.onCompletion().continueWith(end), beats)
                    .select().first(p -> p != end);
        }
        Multi<byte[]> open = f == Framing.EAGER ? Multi.createFrom().item(opening(f)) : Multi.createFrom().empty();
        return Multi.createBy().concatenating().streams(open, all.map(p -> frame(f, p)), Multi.createFrom().item(closing(f)));
    }
}
