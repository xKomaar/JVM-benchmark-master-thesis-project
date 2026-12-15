package thesisbench.domain;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

public final class PinningExperimentService {

    private static final String NATIVE_ACCESS_HINT =
            "native-pin mode requires JVM flag --enable-native-access=ALL-UNNAMED";

    private final ThreadLocal<Object> invocationMonitor = ThreadLocal.withInitial(Object::new);
    private final Object nativeHandleLock = new Object();
    private final AtomicInteger executionCounter = new AtomicInteger();
    private volatile MethodHandle nativeSleepHandle;

    public void runBad(int delayMs) {
        Object monitor = invocationMonitor.get();
        try {
            // Keep the monitor across the blocking call without serializing unrelated requests.
            synchronized (monitor) {
                sleep(delayMs);
                executionCounter.incrementAndGet();
            }
        }
        finally {
            invocationMonitor.remove();
        }
    }

    public void runGood(int delayMs) {
        Object monitor = invocationMonitor.get();
        try {
            sleep(delayMs);
            synchronized (monitor) {
                executionCounter.incrementAndGet();
            }
        }
        finally {
            invocationMonitor.remove();
        }
    }

    public void runNativePin(int delayMs) {
        if (delayMs == 0) {
            executionCounter.incrementAndGet();
            return;
        }

        try {
            sleepNative(delayMs);
        }
        catch (RuntimeException exception) {
            throw exception;
        }
        catch (Throwable throwable) {
            throw new IllegalStateException("Native pinning experiment failed", throwable);
        }

        executionCounter.incrementAndGet();
    }

    public int executionCounter() {
        return executionCounter.get();
    }

    private MethodHandle nativeSleepHandle() {
        MethodHandle existingHandle = nativeSleepHandle;
        if (existingHandle != null) {
            return existingHandle;
        }

        synchronized (nativeHandleLock) {
            if (nativeSleepHandle == null) {
                nativeSleepHandle = createNativeSleepHandle();
            }
            return nativeSleepHandle;
        }
    }

    private void sleep(int delayMs) {
        if (delayMs == 0) {
            return;
        }

        try {
            Thread.sleep(delayMs);
        }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Pinning experiment interrupted", exception);
        }
    }

    private void sleepNative(int delayMs) throws Throwable {
        long deadlineNanos = System.nanoTime() + Math.multiplyExact((long) delayMs, 1_000_000L);
        MethodHandle sleepHandle = nativeSleepHandle();

        while (true) {
            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0) {
                return;
            }

            int remainingMicros = (int) Math.max(1L, Math.min(Integer.MAX_VALUE, (remainingNanos + 999L) / 1_000L));
            int result = (int) sleepHandle.invokeExact(remainingMicros);
            if (result == 0) {
                continue;
            }

            if (Thread.currentThread().isInterrupted()) {
                throw new IllegalStateException("Native pinning experiment interrupted");
            }
            // POSIX usleep may return -1 when interrupted by a signal. During JFR
            // diagnostics this should not turn a benchmark request into HTTP 500.
        }
    }

    private MethodHandle createNativeSleepHandle() {
        try {
            Linker linker = Linker.nativeLinker();
            SymbolLookup symbolLookup = linker.defaultLookup();
            String osName = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);

            if (osName.contains("win")) {
                throw new IllegalStateException("native-pin mode is not supported on Windows in this experiment");
            }

            MemorySegment symbol = symbolLookup.find("usleep")
                    .orElseThrow(() -> new IllegalStateException("Native symbol usleep not found"));

            return linker.downcallHandle(
                    symbol,
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT)
            );
        }
        catch (IllegalCallerException exception) {
            throw new IllegalStateException(NATIVE_ACCESS_HINT, exception);
        }
    }
}
