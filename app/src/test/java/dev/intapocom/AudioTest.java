package dev.intapocom;

import org.junit.Test;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class AudioTest {
    @Test public void speechGainBringsUpQuietSpeechWithoutClippingOrAmplifyingSilence() {
        SpeechGain gain = new SpeechGain(6);
        short[] quiet = new short[160];
        for (int i = 0; i < 30; i++) {
            Arrays.fill(quiet, (short) 400);
            assertEquals(400, gain.apply(quiet, 8000));
        }
        assertEquals(2400, quiet[159]);
        short[] loud = {Short.MIN_VALUE, Short.MAX_VALUE, -8, 8, 0};
        assertEquals(32768, gain.apply(loud, 8000));
        assertEquals(-26000, loud[0]);
        assertEquals(25999, loud[1]);
        assertArrayEquals(new short[]{-8,8,0}, Arrays.copyOfRange(loud, 2, 5));
    }

    @Test public void distinguishesPlaybackDirectionFromTalkWhenRetrying() {
        assertEquals("Audio timed out · retrying", IntercomService.Receiver.receiveError(
                new java.net.SocketTimeoutException()));
        assertEquals("Audio refused (-3) · retrying", IntercomService.Receiver.receiveError(
                new Tapo.Unavailable(-3)));
        assertEquals("Audio decryption failed · retrying", IntercomService.Receiver.receiveError(
                new javax.crypto.BadPaddingException()));
    }

    @Test public void g711Vectors() {
        assertEquals(8, G711.decodeA((byte) 0xd5));
        assertEquals(-8, G711.decodeA((byte) 0x55));
        assertEquals(32256, G711.decodeA((byte) 0xaa));
        assertEquals(-32256, G711.decodeA((byte) 0x2a));
        assertEquals(0, G711.decodeMu((byte) 0xff));
        assertEquals(-32124, G711.decodeMu((byte) 0));
        for (int i = 0; i < 256; i++) {
            assertEquals((byte) i, G711.encodeA(G711.decodeA((byte) i)));
        }
    }

    @Test public void twentyMillisecondFramesAndTimestampRollover() throws Exception {
        TalkPackets mux = new TalkPackets();
        short[] samples = new short[160];
        Arrays.fill(samples, (short) 1000);
        List<short[]> received = new ArrayList<>();
        AudioDemux demux = new AudioDemux((data, rate) -> {
            assertEquals(8000, rate);
            received.add(data);
        });
        demux.accept(TalkPackets.tables());
        for (int i = 0; i < 40; i++) {
            byte[] ts = mux.frame(samples);
            assertEquals(188, ts.length);
            assertEquals(i & 15, ts[3] & 15);
            int pts = ((ts[24] & 255) << 22) | ((ts[25] & 254) << 14)
                    | ((ts[26] & 255) << 7) | ((ts[27] & 254) >> 1);
            assertEquals(1800 * i, pts);
            demux.accept(ts);
        }
        assertEquals(40, received.size());
        for (short[] frame : received) {
            assertEquals(160, frame.length);
            for (short sample : frame) assertEquals(1008, sample);
        }
    }

    @Test public void ignoresNonAudioAndJoinsSplitAudio() throws Exception {
        List<Integer> sizes = new ArrayList<>();
        AudioDemux demux = new AudioDemux((data, rate) -> sizes.add(data.length));
        byte[] first = new TalkPackets().frame(new short[160]);
        first[19] = 0x08;
        first[18] = 1; // 256 bytes plus 8 bytes of PES fields
        demux.accept(first);
        byte[] other = first.clone();
        other[2] = 3;
        other[17] = (byte) 0xe0;
        demux.accept(other);
        byte[] tail = new byte[188];
        tail[0] = 0x47;
        tail[1] = 1;
        tail[3] = 0x11;
        demux.accept(tail);
        demux.accept(tail);
        assertEquals(Arrays.asList(160, 96), sizes);
    }

    @Test public void recognizesNewerMuLawType() throws Exception {
        byte[] tables = TalkPackets.tables();
        tables[188 + 5 + 12] = (byte) 0x91;
        List<Integer> rates = new ArrayList<>();
        AudioDemux demux = new AudioDemux((data, rate) -> rates.add(rate));
        demux.accept(tables);
        demux.accept(new TalkPackets().frame(new short[160]));
        assertEquals(Arrays.asList(16000), rates);
    }

    @Test public void rejectsTruncatedMedia() {
        AudioDemux demux = new AudioDemux((data, rate) -> fail());
        assertThrows(IOException.class, () -> demux.accept(new byte[197]));
    }
}
