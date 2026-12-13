package dev.intapocom;

import org.json.JSONObject;
import org.junit.Test;

import java.net.DatagramPacket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;

import static org.junit.Assert.*;

public class TapoDiscoveryTest {
    private static final String IP = "192.0.2.50";
    private final TapoDiscovery scan;
    private final byte[] probe;

    public TapoDiscoveryTest() throws Exception {
        scan = new TapoDiscovery((Inet4Address) InetAddress.getByName("192.0.2.20"), 24);
        probe = scan.query();
    }

    private static int crc(byte[] data) {
        byte[] copy = data.clone();
        ByteBuffer.wrap(copy).putInt(12, 0x5a6b7c8d);
        CRC32 crc = new CRC32();
        crc.update(copy);
        return (int) crc.getValue();
    }

    private DatagramPacket reply(String host, String type) throws Exception {
        JSONObject device = new JSONObject().put("device_model", "C200").put("ip", host).put("device_type", type);
        byte[] json = new JSONObject().put("result", device).put("error_code", 0).toString().getBytes(StandardCharsets.UTF_8);
        ByteBuffer data = ByteBuffer.allocate(16 + json.length);
        data.putInt(0x02000001).putShort((short)json.length).putShort((short)0x2201);
        data.put(probe, 8, 4).putInt(0).put(json);
        data.putInt(12, crc(data.array()));
        return new DatagramPacket(data.array(), data.capacity(), InetAddress.getByName(host), 20002);
    }

    @Test public void validQueryAndOneResultPerAddress() throws Exception {
        ByteBuffer header = ByteBuffer.wrap(probe);
        assertEquals(0x02000001, header.getInt());
        assertEquals(probe.length - 16, header.getShort());
        assertEquals(0x1100, header.getShort());
        assertEquals(crc(probe), header.getInt(12));
        var json = new JSONObject(new String(probe, 16, probe.length - 16, StandardCharsets.UTF_8));
        assertTrue(json.getJSONObject("params").getString("rsa_key").startsWith("-----BEGIN PUBLIC KEY-----"));
        var response = reply(IP, "SMART.IPCAMERA");
        assertEquals(new TapoDiscovery.Found(IP, "C200"), scan.parse(response));
        response.setPort(20004);
        assertNull(scan.parse(response));
        assertNotNull(scan.parse(reply("192.0.2.51", "SMART.IPCAMERA")));
    }

    @Test public void ignoresNonCamerasWrongAddressesAndDamagedOrUnrelatedReplies() throws Exception {
        assertNull(scan.parse(reply(IP, "SMART.TAPOPLUG")));
        assertNull(scan.parse(reply("192.0.3.20", "SMART.IPCAMERA")));
        var mismatch = reply(IP, "SMART.IPCAMERA");
        mismatch.setAddress(InetAddress.getByName("192.0.2.51"));
        assertNull(scan.parse(mismatch));
        var bad = reply(IP, "SMART.IPCAMERA");
        bad.getData()[12] ^= 1;
        assertNull(scan.parse(bad));
        var old = reply(IP, "SMART.IPCAMERA");
        old.getData()[8] ^= 1;
        ByteBuffer.wrap(old.getData()).putInt(12, crc(old.getData()));
        assertNull(scan.parse(old));
        var shortReply = reply(IP, "SMART.IPCAMERA");
        shortReply.setLength(9);
        assertNull(scan.parse(shortReply));
        assertNotNull(scan.parse(reply(IP, "SMART.IPCAMERA")));
    }
}
