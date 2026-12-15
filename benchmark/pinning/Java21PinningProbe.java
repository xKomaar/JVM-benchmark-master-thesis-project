import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public final class Java21PinningProbe {

    private final AtomicInteger executionCounter = new AtomicInteger();

    public static void main(String[] args) throws Exception {
        Config config = Config.parse(args);
        Java21PinningProbe probe = new Java21PinningProbe();
        Result result = probe.run(config);

        createParentDirectory(config.requestsPath());
        createParentDirectory(config.summaryPath());
        Files.writeString(config.requestsPath(), result.requestsJson());
        Files.writeString(config.summaryPath(), result.summaryJson());

        if (result.failures() > 0) {
            throw new IllegalStateException(result.failures() + " probe invocations failed");
        }
    }

    private static void createParentDirectory(Path path) throws java.io.IOException {
        Path parent = path.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
    }

    private Result run(Config config) throws InterruptedException {
        List<RequestResult> rows = new ArrayList<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int index = 1; index <= config.invocations(); index++) {
                List<Callable<RequestResult>> tasks = new ArrayList<>();
                int lastIndex = Math.min(config.invocations(), index + config.concurrency() - 1);
                for (int taskIndex = index; taskIndex <= lastIndex; taskIndex++) {
                    int currentIndex = taskIndex;
                    tasks.add(() -> runOne(currentIndex, config));
                }
                executor.invokeAll(tasks).forEach(future -> {
                    try {
                        rows.add(future.get());
                    }
                    catch (Exception exception) {
                        rows.add(RequestResult.failure(rows.size() + 1, exception));
                    }
                });
                index = lastIndex;
            }
        }
        rows.sort(Comparator.comparingInt(RequestResult::index));
        return Result.from(config, rows, executionCounter.get());
    }

    private RequestResult runOne(int index, Config config) {
        long started = System.nanoTime();
        String error = null;
        try {
            switch (config.mode()) {
                case "sync-bad" -> runBad(config.delayMs());
                case "sync-good" -> runGood(config.delayMs());
                default -> throw new IllegalArgumentException("mode must be sync-bad or sync-good");
            }
        }
        catch (Exception exception) {
            error = exception.toString();
        }
        long ended = System.nanoTime();
        return new RequestResult(index, error == null, (ended - started) / 1_000_000.0, error);
    }

    private void runBad(int delayMs) throws InterruptedException {
        Object monitor = new Object();
        synchronized (monitor) {
            sleep(delayMs);
            executionCounter.incrementAndGet();
        }
    }

    private void runGood(int delayMs) throws InterruptedException {
        Object monitor = new Object();
        sleep(delayMs);
        synchronized (monitor) {
            executionCounter.incrementAndGet();
        }
    }

    private static void sleep(int delayMs) throws InterruptedException {
        if (delayMs > 0) {
            Thread.sleep(delayMs);
        }
    }

    private record Config(
            String mode,
            int delayMs,
            int invocations,
            int concurrency,
            Path requestsPath,
            Path summaryPath
    ) {
        static Config parse(String[] args) {
            String mode = "sync-bad";
            int delayMs = 100;
            int invocations = 30;
            int concurrency = 5;
            Path requestsPath = Path.of("pinning-requests.json");
            Path summaryPath = Path.of("pinning-summary.json");

            for (int index = 0; index < args.length; index++) {
                String arg = args[index];
                String value = requireValue(args, ++index, arg);
                switch (arg) {
                    case "--mode" -> mode = value;
                    case "--delay-ms" -> delayMs = parsePositiveOrZero(arg, value);
                    case "--invocations" -> invocations = parsePositive(arg, value);
                    case "--concurrency" -> concurrency = parsePositive(arg, value);
                    case "--requests-out" -> requestsPath = Path.of(value);
                    case "--summary-out" -> summaryPath = Path.of(value);
                    default -> throw new IllegalArgumentException("Unknown argument: " + arg);
                }
            }

            if (!mode.equals("sync-bad") && !mode.equals("sync-good")) {
                throw new IllegalArgumentException("mode must be sync-bad or sync-good");
            }
            return new Config(mode, delayMs, invocations, concurrency, requestsPath, summaryPath);
        }

        private static String requireValue(String[] args, int index, String name) {
            if (index >= args.length) {
                throw new IllegalArgumentException(name + " requires a value");
            }
            return args[index];
        }

        private static int parsePositive(String name, String value) {
            int parsed = Integer.parseInt(value);
            if (parsed <= 0) {
                throw new IllegalArgumentException(name + " must be positive");
            }
            return parsed;
        }

        private static int parsePositiveOrZero(String name, String value) {
            int parsed = Integer.parseInt(value);
            if (parsed < 0) {
                throw new IllegalArgumentException(name + " must be zero or positive");
            }
            return parsed;
        }
    }

    private record RequestResult(int index, boolean success, double latencyMs, String error) {
        static RequestResult failure(int index, Exception exception) {
            return new RequestResult(index, false, 0.0, exception.toString());
        }

        String toJson() {
            return """
                    {
                      "index": %d,
                      "success": %s,
                      "latencyMs": %.6f,
                      "error": %s
                    }""".formatted(index, success, latencyMs, jsonStringOrNull(error));
        }
    }

    private record Result(Config config, List<RequestResult> rows, int executionCounter) {
        static Result from(Config config, List<RequestResult> rows, int executionCounter) {
            return new Result(config, rows, executionCounter);
        }

        long successes() {
            return rows.stream().filter(RequestResult::success).count();
        }

        long failures() {
            return rows.size() - successes();
        }

        String requestsJson() {
            return "[\n" + joinJson(rows.stream().map(RequestResult::toJson).toList()) + "\n]\n";
        }

        String summaryJson() {
            List<Double> latencies = rows.stream()
                    .filter(RequestResult::success)
                    .map(RequestResult::latencyMs)
                    .sorted()
                    .toList();
            return """
                    {
                      "mode": %s,
                      "delayMs": %d,
                      "invocations": %d,
                      "concurrency": %d,
                      "successes": %d,
                      "failures": %d,
                      "latencyMs": {
                        "average": %s,
                        "median": %s,
                        "min": %s,
                        "max": %s
                      },
                      "virtualThreadPinnedEvents": null,
                      "probe": "java21-legacy-sync",
                      "threadModel": "virtual",
                      "javaVersion": %s,
                      "javaVmName": %s,
                      "executionCounter": %d,
                      "finishedAt": %s
                    }
                    """.formatted(
                    jsonString(config.mode()),
                    config.delayMs(),
                    config.invocations(),
                    config.concurrency(),
                    successes(),
                    failures(),
                    jsonNumberOrNull(average(latencies)),
                    jsonNumberOrNull(median(latencies)),
                    jsonNumberOrNull(latencies.isEmpty() ? null : latencies.getFirst()),
                    jsonNumberOrNull(latencies.isEmpty() ? null : latencies.getLast()),
                    jsonString(System.getProperty("java.version")),
                    jsonString(System.getProperty("java.vm.name")),
                    executionCounter,
                    jsonString(Instant.now().toString())
            );
        }

        private static Double average(List<Double> values) {
            if (values.isEmpty()) {
                return null;
            }
            double sum = 0.0;
            for (double value : values) {
                sum += value;
            }
            return sum / values.size();
        }

        private static Double median(List<Double> values) {
            if (values.isEmpty()) {
                return null;
            }
            int middle = values.size() / 2;
            if (values.size() % 2 == 1) {
                return values.get(middle);
            }
            return (values.get(middle - 1) + values.get(middle)) / 2.0;
        }
    }

    private static String joinJson(List<String> values) {
        return String.join(",\n", values);
    }

    private static String jsonNumberOrNull(Double value) {
        if (value == null) {
            return "null";
        }
        return String.format(Locale.ROOT, "%.6f", value);
    }

    private static String jsonStringOrNull(String value) {
        if (value == null) {
            return "null";
        }
        return jsonString(value);
    }

    private static String jsonString(String value) {
        return "\"" + escapeJson(value) + "\"";
    }

    private static String escapeJson(String value) {
        StringBuilder builder = new StringBuilder();
        for (int index = 0; index < value.length(); index++) {
            char ch = value.charAt(index);
            switch (ch) {
                case '"' -> builder.append("\\\"");
                case '\\' -> builder.append("\\\\");
                case '\b' -> builder.append("\\b");
                case '\f' -> builder.append("\\f");
                case '\n' -> builder.append("\\n");
                case '\r' -> builder.append("\\r");
                case '\t' -> builder.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        builder.append(String.format(Locale.ROOT, "\\u%04x", (int) ch));
                    }
                    else {
                        builder.append(ch);
                    }
                }
            }
        }
        return builder.toString();
    }
}
