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
    @Test(timeout = 30000) public void concurrentTalkListenAndReconnect() throws Exception {
        String config = System.getenv("INTAPOCOM_TEST_CAMERA");
        assumeTrue(config != null && !config.isEmpty());
        Properties values = new Properties();
        try (Reader reader = Files.newBufferedReader(Paths.get(config))) { values.load(reader); }
        Camera camera = new Camera("test", "Test", values.getProperty("ip"), values.getProperty("password"));
        for (int cycle = 0; cycle < 2; cycle++) checkCycle(camera);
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
