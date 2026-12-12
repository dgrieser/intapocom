package dev.intapocom;

import org.junit.Test;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

// Opt-in only. Does not use a microphone or write camera media to disk.
public class LiveCameraTest {
    private Camera configuredCamera() throws Exception {
        String config = System.getenv("INTAPOCOM_TEST_CAMERA");
        assumeTrue(config != null && !config.isEmpty());
        Properties values = new Properties();
        try (Reader reader = Files.newBufferedReader(Paths.get(config))) { values.load(reader); }
        return new Camera("test", "Test", values.getProperty("ip"), values.getProperty("password"));
    }

    @Test(timeout = 10000) public void checksCredentialsWithoutOpeningMedia() throws Exception {
        Camera camera = configuredCamera();
        long start = System.nanoTime();
        try (Tapo tapo = new Tapo()) { tapo.checkLogin(camera); }
        report("Login verified", start);
    }

    @Test(timeout = 30000) public void concurrentTalkListenAndReconnect() throws Exception {
        Camera camera = configuredCamera();
        for (int cycle = 0; cycle < 2; cycle++) checkCycle(camera);
    }

    @Test(timeout = 30000) public void openLineRecoversWithoutAnotherTap() throws Exception {
        Camera camera = configuredCamera();
        AtomicReference<Tapo> channel = new AtomicReference<>();
        AtomicReference<String> failure = new AtomicReference<>();
        AtomicInteger received = new AtomicInteger();
        TalkSession.Factory factory = new TalkSession.Factory() {
            public TalkSession.Transport connect() {
                Tapo tapo = new Tapo();
                channel.set(tapo);
                return tapo;
            }

            public TalkSession.Source microphone() {
                return new TalkSession.Source() {
                    public short[] read() throws java.io.IOException {
                        try { Thread.sleep(20); } catch (InterruptedException stopped) { throw new java.io.IOException(); }
                        return new short[TalkPackets.SAMPLES];
                    }
                    public void close() {}
                };
            }
        };
        var executor = Executors.newSingleThreadExecutor();
        EchoControl echo = new EchoControl();
        try (TalkSession call = new TalkSession(camera, factory, echo, (session, error) -> failure.set(error));
             Tapo listener = new Tapo()) {
            var playback = executor.submit(() -> {
                listener.open(camera, false);
                try (var speaker = echo.new Speaker()) {
                    listener.listen((data, rate) -> {
                        speaker.suppress(data, rate);
                        speaker.played(data, data.length, rate);
                        received.addAndGet(data.length);
                    });
                }
                return null;
            });
            call.start();
            await(() -> call.sendingCount() > 0 && received.get() > 0);
            Tapo first = channel.get();
            call.pause();
            int pausedAt = received.get();
            Thread.sleep(5100);
            assertTrue("Listening stalled during pause", received.get() - pausedAt > 24000);
            long start = System.nanoTime();
            call.start();
            await(() -> call.sendingCount() > 0);
            report("Resumed talk", start);
            assertSame(first, channel.get());
            Thread.sleep(1200);
            start = System.nanoTime();
            first.close();
            await(() -> channel.get() != first && call.sendingCount() > 0);
            report("Recovered after connection loss", start);
            int before = received.get();
            Thread.sleep(3000);
            assertTrue(call.sendingCount() > 0);
            assertTrue(received.get() - before > 8000);
            assertNull(failure.get());
            if (playback.isDone()) playback.get();
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test(timeout = 20000) public void groupTalkWithTwoCameras() throws Exception {
        Camera first = configuredCamera();
        String other = System.getenv("INTAPOCOM_SECOND_HOST");
        assumeTrue(other != null && !other.isEmpty());
        Camera second = new Camera("other", "Other", other, first.password);
        AtomicInteger microphones = new AtomicInteger();
        AtomicReference<String> failure = new AtomicReference<>();
        TalkSession.Factory factory = new TalkSession.Factory() {
            public TalkSession.Transport connect() { return new Tapo(); }
            public TalkSession.Source microphone() {
                microphones.incrementAndGet();
                return new TalkSession.Source() {
                    public short[] read() throws java.io.IOException {
                        try { Thread.sleep(20); } catch (InterruptedException stopped) { throw new java.io.IOException(); }
                        return new short[TalkPackets.SAMPLES];
                    }
                    public void close() {}
                };
            }
        };
        try (TalkSession call = new TalkSession(java.util.List.of(first, second), factory, new EchoControl(),
                (session, error) -> failure.set(error))) {
            long start = System.nanoTime();
            call.start();
            await(() -> call.sendingCount() == 2);
            report("Both transmitters live", start);
            Thread.sleep(1000);
            assertEquals(2, call.sendingCount());
            assertEquals(1, microphones.get());
            call.pause();
            Thread.sleep(500);
            assertEquals(0, call.sendingCount());
            call.start();
            await(() -> call.sendingCount() == 2);
            assertEquals(2, microphones.get());
            assertNull(failure.get());
        }
    }

    private static void await(java.util.function.BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(7);
        while (!condition.getAsBoolean() && System.nanoTime() < end) Thread.sleep(10);
        assertTrue(condition.getAsBoolean());
    }

    private void checkCycle(Camera camera) throws Exception {
        var executor = Executors.newSingleThreadExecutor();
        CountDownLatch first = new CountDownLatch(1);
        AtomicInteger samples = new AtomicInteger();
        AtomicReference<Exception> error = new AtomicReference<>();
        long started = System.nanoTime();
        try (Tapo receive = new Tapo()) {
            executor.submit(() -> {
                try {
                    receive.open(camera, false);
                    receive.listen((pcm, rate) -> {
                        if (samples.getAndAdd(pcm.length) == 0) {
                            report("First camera audio", started);
                            first.countDown();
                        }
                    });
                } catch (Exception e) {
                    error.set(e);
                    first.countDown();
                }
            });
            for (int press = 0; press < 2; press++) {
                long time = System.nanoTime();
                try (Tapo send = new Tapo()) {
                    send.open(camera, true);
                    report("Talk ready", time);
                    assertTrue(first.await(5, TimeUnit.SECONDS));
                    if (error.get() != null) throw error.get();
                    int before = samples.get();
                    for (int i = 0; i < 40; i++) {
                        send.send(new short[TalkPackets.SAMPLES]);
                        Thread.sleep(20);
                    }
                    assertTrue("No camera audio during talk", samples.get() - before > 1600);
                }
                int after = samples.get();
                Thread.sleep(600);
                assertTrue("Camera stopped on release", samples.get() - after > 1600);
                if (error.get() != null) throw error.get();
            }
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    private static void report(String event, long start) {
        System.out.println(event + " in " + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) + " ms");
    }
}
