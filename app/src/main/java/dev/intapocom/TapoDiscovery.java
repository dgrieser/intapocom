package dev.intapocom;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.zip.CRC32;

// TP-Link Discovery Protocol v2. Only the public camera model and sender IP
// are needed. Never open a stream or send credentials during discovery.
final class TapoDiscovery {
    record Found(String host, String model) {}

    private static final int HEADER = 16;
    private static final int MAX_PACKET = 8192;
    private static final int PROBE = 0x02000001;
    private static final int[] PORTS = {20002, 20004};
    private final int requestId = new SecureRandom().nextInt();
    private final Set<String> seen = new HashSet<>();
    private final int address, mask;

    TapoDiscovery(Inet4Address local, int prefix) {
        if (prefix < 1 || prefix > 30) throw new IllegalArgumentException("Invalid broadcast prefix");
        address = ByteBuffer.wrap(local.getAddress()).getInt();
        mask = -1 << (32 - prefix);
    }

    private static int checksum(byte[] bytes, int length) {
        CRC32 crc = new CRC32();
        crc.update(bytes, 0, 12);
        crc.update(new byte[]{0x5a, 0x6b, 0x7c, (byte) 0x8d});
        crc.update(bytes, HEADER, length - HEADER);
        return (int) crc.getValue();
    }

    byte[] query() throws GeneralSecurityException, JSONException {
        // C200 firmware can ignore an empty probe. Supply a fresh public key
        // for its optional encrypted fields and discard the private key.
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        byte[] key = generator.generateKeyPair().getPublic().getEncoded();
        String pem = "-----BEGIN PUBLIC KEY-----\n"
                + Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(key)
                + "\n-----END PUBLIC KEY-----\n";
        byte[] body = new JSONObject().put("params", new JSONObject().put("rsa_key", pem))
                .toString().getBytes(StandardCharsets.UTF_8);
        ByteBuffer packet = ByteBuffer.allocate(HEADER + body.length);
        packet.putInt(PROBE).putShort((short) body.length).putShort((short) 0x1100)
                .putInt(requestId).putInt(0).put(body);
        packet.putInt(12, checksum(packet.array(), packet.capacity()));
        return packet.array();
    }

    Found parse(DatagramPacket packet) {
        if (!(packet.getAddress() instanceof Inet4Address sender)
                || (packet.getPort() != 20002 && packet.getPort() != 20004)
                || packet.getOffset() != 0 || packet.getLength() <= HEADER || packet.getLength() > MAX_PACKET) return null;
        int ip = ByteBuffer.wrap(sender.getAddress()).getInt();
        if ((ip & mask) != (address & mask) || ip == address || ip == (address | ~mask)
                || ip == (address & mask) || sender.isMulticastAddress()) return null;
        String host = sender.getHostAddress();
        if (seen.contains(host)) return null;

        ByteBuffer data = ByteBuffer.wrap(packet.getData());
        if (data.getInt() != PROBE || data.getShort() != packet.getLength() - HEADER
                || (data.get(6) & 2) == 0 || data.getInt(8) != requestId) return null;
        byte[] bytes = packet.getData();
        if (data.getInt(12) != checksum(bytes, packet.getLength())) return null;
        try {
            JSONObject reply = new JSONObject(new String(bytes, HEADER, packet.getLength() - HEADER, StandardCharsets.UTF_8));
            JSONObject device = reply.optJSONObject("result");
            if (reply.optInt("error_code", -1) != 0 || device == null
                    || !"SMART.IPCAMERA".equals(device.optString("device_type"))
                    || !host.equals(device.optString("ip", host))) return null;
            String model = device.optString("device_model", "");
            if (!model.matches("[A-Za-z0-9][A-Za-z0-9 ._()/-]{0,39}")) return null;
            seen.add(host);
            return new Found(host, model);
        } catch (JSONException e) {
            return null;
        }
    }

    void scan(DatagramSocket socket, Consumer<Found> found) throws IOException, GeneralSecurityException, JSONException {
        socket.setBroadcast(true);
        byte[] probe = query();
        InetAddress local = InetAddress.getByAddress(ByteBuffer.allocate(4).putInt(address | ~mask).array());
        InetAddress limited = InetAddress.getByName("255.255.255.255");
        byte[] buffer = new byte[MAX_PACKET + 1];
        DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
        boolean sent = false;
        for (int round = 0; round < 3 && !Thread.currentThread().isInterrupted(); round++) {
            for (int port : PORTS) {
                try {
                    socket.send(new DatagramPacket(probe, probe.length, round == 1 ? local : limited, port));
                    sent = true;
                } catch (IOException e) {
                    // Some interfaces only route one of the two broadcast addresses.
                    if (socket.isClosed()) throw e;
                }
            }
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
            while (sent && !Thread.currentThread().isInterrupted() && seen.size() < 128) {
                long left = deadline - System.nanoTime();
                if (left <= 0) break;
                socket.setSoTimeout((int) Math.min(200, 1 + TimeUnit.NANOSECONDS.toMillis(left)));
                packet.setLength(buffer.length);
                try {
                    socket.receive(packet);
                } catch (SocketTimeoutException timeout) {
                    continue;
                }
                Found camera = parse(packet);
                if (camera != null) found.accept(camera);
            }
        }
        if (!sent && !Thread.currentThread().isInterrupted()) throw new IOException("Cannot broadcast on this network");
    }
}
