package dev.intapocom;

import org.junit.Test;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

public class TalkSessionTest {
    private final Camera camera = new Camera("test", "Desk", "localhost", "");
    private final AtomicReference<String> error = new AtomicReference<>();

    static final class FakeAudio implements TalkSession.Factory {
        final AtomicInteger connections = new AtomicInteger();
        final AtomicInteger microphones = new AtomicInteger();
        final AtomicInteger releases = new AtomicInteger();
        final LinkedBlockingQueue<Integer> sent = new LinkedBlockingQueue<>();
        final CountDownLatch ready = new CountDownLatch(1);
        boolean stall, interrupt, reject;
        String stallId, rejectId;

        public TalkSession.Source microphone() {
            int id = microphones.incrementAndGet();
            return new TalkSession.Source() {
                public short[] read() throws IOException {
                    try { Thread.sleep(10); } catch (InterruptedException stopped) { throw new IOException(); }
                    return new short[]{(short) id};
                }

                public void close() { releases.incrementAndGet(); }
            };
        }

        public TalkSession.Transport connect() {
            return new TalkSession.Transport() {
                int attempt;

                public void open(Camera c, boolean talk) throws Exception {
                    attempt = connections.incrementAndGet();
                    if (reject || c.id.equals(rejectId)) throw new Tapo.Rejected("Check Tapo password");
                    if (stall || c.id.equals(stallId)) ready.await();
                    if (interrupt && attempt == 1) throw new IOException("Busy");
                }

                public void send(short[] samples) throws IOException {
                    if (interrupt && attempt == 2) throw new IOException("Dropped");
                    sent.add((int) samples[0]);
                }

                public void close() {}
            };
        }
    }

    private TalkSession session(FakeAudio fake) {
        return new TalkSession(camera, fake, new EchoControl(), (session, message) -> error.set(message));
    }

    @Test public void releasesMicrophoneButReusesTransport() throws Exception {
        FakeAudio fake = new FakeAudio();
        try (TalkSession session = session(fake)) {
            session.start();
            assertEquals(Integer.valueOf(1), fake.sent.poll(2, TimeUnit.SECONDS));
            session.pause();
            waitFor(() -> fake.releases.get() == 1);
            fake.sent.clear();
            assertNull(fake.sent.poll(80, TimeUnit.MILLISECONDS));
            session.start();
            assertEquals(Integer.valueOf(2), fake.sent.poll(2, TimeUnit.SECONDS));
            assertEquals(1, fake.connections.get());
        }
        waitFor(() -> fake.releases.get() == 2);
        assertNull(error.get());
    }

    @Test public void releaseDuringHandshakeDiscardsBufferedAudio() throws Exception {
        FakeAudio fake = new FakeAudio();
        fake.stall = true;
        try (TalkSession session = session(fake)) {
            session.start();
            waitFor(() -> fake.microphones.get() == 1 && fake.connections.get() == 1);
            Thread.sleep(60);
            session.pause();
            fake.ready.countDown();
            waitFor(() -> fake.releases.get() == 1);
            assertNull(fake.sent.poll(100, TimeUnit.MILLISECONDS));
            session.start();
            assertEquals(Integer.valueOf(2), fake.sent.poll(2, TimeUnit.SECONDS));
        }
    }

    @Test public void retriesBusyAndDroppedConnectionsDuringActiveCall() throws Exception {
        FakeAudio fake = new FakeAudio();
        fake.interrupt = true;
        try (TalkSession session = session(fake)) {
            session.start();
            assertEquals(Integer.valueOf(1), fake.sent.poll(3, TimeUnit.SECONDS));
            assertEquals(3, fake.connections.get());
            assertEquals(1, fake.microphones.get());
        }
        assertNull(error.get());
    }

    @Test public void authenticationFailureEndsTransmission() throws Exception {
        FakeAudio fake = new FakeAudio();
        fake.reject = true;
        try (TalkSession session = session(fake)) {
            session.start();
            waitFor(() -> error.get() != null);
            assertEquals("Check Tapo password", error.get());
            assertEquals(1, fake.connections.get());
            assertTrue(fake.sent.isEmpty());
        }
    }

    @Test public void groupSharesOneMicrophoneAndIsolatesSlowOrRejectedCameras() throws Exception {
        FakeAudio fake = new FakeAudio();
        fake.stallId = "slow";
        fake.rejectId = "denied";
        var slow = new Camera("slow", "Slow", "slow.local", "");
        var denied = new Camera("denied", "Denied", "denied.local", "");
        try (TalkSession call = new TalkSession(java.util.List.of(camera, slow, denied), fake, new EchoControl(),
                (session, message) -> error.set(message))) {
            call.start();
            waitFor(() -> call.sendingCount() == 1 && call.status(denied).equals("Check Tapo password"));
            assertEquals("Mic live", call.status(camera));
            assertEquals(1, fake.microphones.get());
            fake.ready.countDown();
            waitFor(() -> call.sendingCount() == 2);
            call.pause();
            waitFor(() -> fake.releases.get() == 1);
            assertEquals(0, call.sendingCount());
            call.start();
            waitFor(() -> call.sendingCount() == 2);
            assertEquals(2, fake.microphones.get());
            assertEquals(3, fake.connections.get());
        }
        waitFor(() -> fake.releases.get() == 2);
        assertNull(error.get());
    }

    private static void waitFor(java.util.function.BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (!condition.getAsBoolean() && System.nanoTime() < end) Thread.sleep(5);
        assertTrue(condition.getAsBoolean());
    }
}
