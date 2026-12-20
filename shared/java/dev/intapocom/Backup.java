package dev.intapocom;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

final class Backup {
    static final String WATCH_PATH = "/intapocom/settings/v1";
    static final int MESSAGE_LIMIT = 90_000;
    record Settings(List<Camera> cameras, TileStyle.Meter meter, boolean openLine, List<CameraGroup> groups) {
        Settings(List<Camera> cameras, TileStyle.Meter meter, boolean openLine) {
            this(cameras, meter, openLine, java.util.Collections.emptyList());
        }
    }

    // Format v1 fixes the work factor and sizes. Never take KDF parameters from an untrusted file.
    private static final byte[] MAGIC = "INTAPO01".getBytes(StandardCharsets.US_ASCII);
    private static final int HEADER = MAGIC.length + 16 + 12;
    static final int MAX_BYTES = 1024 * 1024;

    private static Cipher cipher(int mode, char[] password, byte[] header) throws GeneralSecurityException {
        byte[] salt = Arrays.copyOfRange(header, MAGIC.length, MAGIC.length + 16);
        PBEKeySpec spec = new PBEKeySpec(password, salt, 600_000, 256);
        byte[] key = null;
        try {
            key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, header, HEADER - 12, 12));
            cipher.updateAAD(header);
            return cipher;
        } finally {
            spec.clearPassword();
            if (key != null) Arrays.fill(key, (byte) 0);
        }
    }

    static byte[] encrypt(Settings settings, char[] password) throws Exception {
        if (password.length == 0 || settings.cameras.isEmpty()) throw new IllegalArgumentException();
        byte[] header = new byte[HEADER];
        new SecureRandom().nextBytes(header);
        System.arraycopy(MAGIC, 0, header, 0, MAGIC.length);
        byte[] plain = new JSONObject().put("cameras", Camera.encode(settings.cameras))
                .put("groups", CameraGroup.encode(settings.groups))
                .put("meter", settings.meter.name()).put("openLine", settings.openLine)
                .toString().getBytes(StandardCharsets.UTF_8);
        try {
            if (plain.length + HEADER + 16 > MAX_BYTES) throw new IOException("Backup too large");
            byte[] data = cipher(Cipher.ENCRYPT_MODE, password, header).doFinal(plain);
            return ByteBuffer.allocate(HEADER + data.length).put(header).put(data).array();
        } finally {
            Arrays.fill(plain, (byte) 0);
        }
    }

    static Settings decrypt(InputStream stream, char[] password) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] block = new byte[8192];
        for (int n; (n = stream.read(block)) != -1;) {
            if (n == 0 || buffer.size() + n > MAX_BYTES) throw new IOException("Invalid file length");
            buffer.write(block, 0, n);
        }
        byte[] file = buffer.toByteArray();
        if (password.length == 0 || file.length <= HEADER + 16
                || !Arrays.equals(MAGIC, Arrays.copyOf(file, MAGIC.length))) throw new IOException("Invalid backup");
        byte[] plain = cipher(Cipher.DECRYPT_MODE, password, Arrays.copyOf(file, HEADER))
                .doFinal(file, HEADER, file.length - HEADER);
        try {
            JSONObject json = new JSONObject(new String(plain, StandardCharsets.UTF_8));
            List<Camera> cameras = Camera.decode(json.getJSONArray("cameras"), false);
            if (cameras.isEmpty() || !(json.get("openLine") instanceof Boolean)) throw new IOException("Invalid backup");
            return new Settings(cameras, TileStyle.Meter.fromStored(json.getString("meter")), json.getBoolean("openLine"),
                    CameraGroup.decode(json, cameras));
        } finally {
            Arrays.fill(plain, (byte) 0);
        }
    }
}
