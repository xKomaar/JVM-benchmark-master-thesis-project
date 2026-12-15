package thesisbench.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PinningExperimentServiceTest {

    private final PinningExperimentService service = new PinningExperimentService();

    @Test
    void shouldRunBadWithoutUnexpectedException() {
        assertDoesNotThrow(() -> service.runBad(0));
        assertEquals(1, service.executionCounter());
    }

    @Test
    void shouldRunGoodWithoutUnexpectedException() {
        assertDoesNotThrow(() -> service.runGood(0));
        assertEquals(1, service.executionCounter());
    }

    @Test
    void shouldHandleShortDelayInBothModes() {
        assertDoesNotThrow(() -> service.runBad(10));
        assertDoesNotThrow(() -> service.runGood(10));
        assertEquals(2, service.executionCounter());
    }

    @Test
    void shouldNotSerializeConcurrentBadModeExecutions() throws Exception {
        int taskCount = 4;
        int delayMs = 500;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        long startedAt = System.nanoTime();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int index = 0; index < taskCount; index++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    service.runBad(delayMs);
                    return null;
                }));
            }

            start.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        }
        long elapsedMs = (System.nanoTime() - startedAt) / 1_000_000;

        assertTrue(elapsedMs < delayMs * taskCount * 0.75, "bad mode executions were serialized");
        assertEquals(taskCount, service.executionCounter());
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void shouldRunNativePinWithoutUnexpectedException() {
        assertDoesNotThrow(() -> service.runNativePin(10));
        assertEquals(1, service.executionCounter());
    }
}
