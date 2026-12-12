package dev.intapocom;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class Tapo implements Closeable, TalkSession.Transport {
    static final class Rejected extends IOException {
        Rejected(String reason) { super(reason); }
    }

    static final class Unavailable extends IOException {
        final int code;
        Unavailable(int code) {
            super("Camera session unavailable");
            this.code = code;
        }
    }

    private static final String BOUNDARY = "----client-stream-boundary--\r\n";
    private static final String TALK = "{\"params\":{\"talk\":{\"mode\":\"aec\"},\"method\":\"get\"},\"seq\":3,\"type\":\"request\"}";
    // C200 delivers a multiplexed transport even with video disabled. Minimize its bandwidth.
    private static final String LISTEN = "{\"params\":{\"preview\":{\"audio\":[\"enable\"],\"channels\":[0],\"resolutions\":[\"VGA\"]},\"method\":\"get\"},\"seq\":1,\"type\":\"request\"}";
    interface Connector {
        void connect(Socket socket, String host, int port, int timeout) throws IOException;
    }
    static volatile Connector connector = (socket, host, port, timeout) ->
            socket.connect(new InetSocketAddress(host, port), timeout);

    private final Socket socket = new Socket();
    private BufferedInputStream in;
    private OutputStream out;
    private Cipher cipher;
    private byte[] audioHeader;
    private final TalkPackets packets = new TalkPackets();

    private void authenticate(Camera camera, boolean talk) throws Exception {
        connector.connect(socket, camera.host, 8800, 2500);
        socket.setTcpNoDelay(true);
        // Keep stale speech from accumulating in the TCP queue on a poor link.
        if (talk) socket.setSendBufferSize(8192);
        socket.setSoTimeout(3500);
        in = new BufferedInputStream(socket.getInputStream(), 32768);
        out = socket.getOutputStream();
        String request = "POST /stream HTTP/1.1\r\nHost: " + camera.host + ":8800\r\n"
                + "Content-Type: multipart/mixed; boundary=--client-stream-boundary--\r\nContent-Length: 0\r\n";
        write(request + "\r\n");
        if (!line().contains(" 401 ")) throw new IOException("Missing challenge");
        Map<String, String> challenge = headers();
        String auth = challenge.get("www-authenticate");
        if (auth == null || !auth.startsWith("Digest ")) throw new IOException("Unknown login");
        body(challenge);
        String password = hex(auth.contains("encrypt_type=\"3\"") ? "SHA-256" : "MD5",
                camera.password).toUpperCase(Locale.ROOT);
        write(request + "Authorization: " + authorization(auth, password) + "\r\n\r\n");
        String status = line();
        if (status.contains(" 401 ") || status.contains(" 403 ")) throw new Rejected("Check Tapo password");
        if (!status.contains(" 200 ")) throw new IOException("Camera unavailable");
        Map<String, String> response = headers();
        if (!talk) {
            String nonce = field(response.get("key-exchange"), "nonce");
            cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(md5(nonce + ":" + password), "AES"),
                    new IvParameterSpec(md5("admin:" + nonce)));
        }
    }

    // Only the challenge and authenticated HTTP response. No preview or talk session.
    void checkLogin(Camera camera) throws Exception {
        authenticate(camera, false);
    }

    @Override public void open(Camera camera, boolean talk) throws Exception {
        authenticate(camera, talk);
        String json = talk ? TALK : LISTEN;
        write(BOUNDARY + "Content-Type: application/json\r\nContent-Length: " + json.length()
                + "\r\n\r\n" + json + "\r\n");
        JSONObject params = null;
        for (int i = 0; i < 8; i++) {
            JSONObject reply = new JSONObject(new String(body(part()), StandardCharsets.UTF_8));
            if ("notification".equals(reply.optString("type"))) continue;
            params = reply.optJSONObject("params");
            break;
        }
        String session = params == null ? "" : params.optString("session_id", "");
        if (params == null || params.optInt("error_code", 0) != 0 || !session.matches("[a-zA-Z0-9_-]+")) {
            throw new Unavailable(params == null ? 0 : params.optInt("error_code", 0));
        }
        // Some C200 revisions pause delivery for several seconds when talk closes.
        if (!talk) socket.setSoTimeout(5000);
        if (talk) {
            String prefix = BOUNDARY + "Content-Type: audio/mp2t\r\nX-If-Encrypt: 0\r\nX-Session-Id: "
                    + session + "\r\nContent-Length: ";
            byte[] tables = TalkPackets.tables();
            write(prefix + tables.length + "\r\n\r\n");
            out.write(tables);
            audioHeader = (prefix + "188\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
        }
    }

    @Override public void send(short[] samples) throws IOException {
        byte[] frame = packets.frame(samples);
        byte[] message = new byte[audioHeader.length + frame.length];
        System.arraycopy(audioHeader, 0, message, 0, audioHeader.length);
        System.arraycopy(frame, 0, message, audioHeader.length, frame.length);
        out.write(message);
    }

    void listen(AudioDemux.Sink sink) throws Exception {
        AudioDemux demux = new AudioDemux(sink);
        while (!socket.isClosed()) {
            Map<String, String> header = part();
            byte[] data = body(header);
            if ("application/json".equals(header.get("content-type"))) continue;
            if (!"0".equals(header.get("x-if-encrypt"))) data = cipher.doFinal(data);
            demux.accept(data);
        }
    }

    private static String authorization(String auth, String password) throws Exception {
        String realm = field(auth, "realm");
        String nonce = field(auth, "nonce");
        String random = UUID.randomUUID().toString().replace("-", "");
        String ha1 = hex("MD5", "admin:" + realm + ":" + password);
        String ha2 = hex("MD5", "POST:/stream");
        String response = hex("MD5", ha1 + ":" + nonce + ":00000001:" + random + ":auth:" + ha2);
        String header = "Digest username=\"admin\", realm=\"" + realm + "\", nonce=\"" + nonce
                + "\", uri=\"/stream\", qop=auth, nc=00000001, cnonce=\"" + random + "\", response=\""
                + response + "\"";
        if (auth.contains("opaque=")) header += ", opaque=\"" + field(auth, "opaque") + "\", algorithm=MD5";
        return header;
    }

    private static String field(String header, String name) throws IOException {
        Matcher match = Pattern.compile(name + "=\"([^\"]*)\"").matcher(header == null ? "" : header);
        if (!match.find()) throw new IOException("Missing " + name);
        return match.group(1);
    }

    private static byte[] md5(String value) throws Exception {
        return MessageDigest.getInstance("MD5").digest(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String hex(String algorithm, String value) throws Exception {
        byte[] data = MessageDigest.getInstance(algorithm).digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder text = new StringBuilder();
        for (byte b : data) text.append(Integer.toHexString(256 | (b & 255)), 1, 3);
        return text.toString();
    }

    private void write(String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.UTF_8));
    }

    private Map<String, String> part() throws IOException {
        String boundary;
        do { boundary = line(); } while (boundary.isEmpty());
        if (!boundary.equals("----device-stream-boundary--")) throw new IOException("Invalid boundary");
        return headers();
    }

    private Map<String, String> headers() throws IOException {
        Map<String, String> result = new HashMap<>();
        for (int count = 0; count < 48; count++) {
            String row = line();
            if (row.isEmpty()) return result;
            int split = row.indexOf(':');
            if (split < 1) throw new IOException("Invalid header");
            result.put(row.substring(0, split).toLowerCase(Locale.ROOT), row.substring(split + 1).trim());
        }
        throw new IOException("Too many headers");
    }

    private String line() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        while (bytes.size() < 4096) {
            int b = in.read();
            if (b == -1) throw new EOFException();
            if (b == '\n') return bytes.toString("US-ASCII");
            if (b != '\r') bytes.write(b);
        }
        throw new IOException("Header too long");
    }

    private byte[] body(Map<String, String> headers) throws IOException {
        int length = Integer.parseInt(headers.getOrDefault("content-length", "0"));
        if (length < 0 || length > 2 * 1024 * 1024) throw new IOException("Bad part size");
        byte[] bytes = new byte[length];
        for (int i = 0; i < length;) {
            int read = in.read(bytes, i, length - i);
            if (read < 0) throw new EOFException();
            i += read;
        }
        return bytes;
    }

    @Override public void close() {
        try { socket.close(); } catch (IOException ignored) {}
    }
}
