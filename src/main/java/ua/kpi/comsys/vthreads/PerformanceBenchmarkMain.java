package ua.kpi.comsys.vthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Навантажувальний бенчмарк трьох підходів: ThreadPool, CompletableFuture, Virtual Threads.
 *
 * <p>Для кожного підходу: прогрів (1 000 запитів), фаза виконання (10 000 одночасних
 * запитів), фіксація throughput, p50/p95/p99 latency, піку платформних потоків ОС та heap.
 * Наприкінці виводиться порівняльна таблиця.
 *
 * <p>Запуск: {@code ./gradlew run} або {@code ./gradlew run --args="--requests=10000 --pool-size=10"}.
 */
public final class PerformanceBenchmarkMain {

    private PerformanceBenchmarkMain() {
    }

    public static void main(String[] args) {
        BenchmarkConfig config;
        try {
            config = BenchmarkConfig.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Invalid arguments: " + e.getMessage());
            System.err.println("Usage: [--requests=N] [--warmup=N] [--pool-size=N]");
            System.exit(2);
            return;
        }

        printHeader(config);
        BenchmarkRunner runner = new BenchmarkRunner(config.warmup(), config.requests());

        List<Approach> approaches = List.of(
                new Approach("ThreadPoolExecutor (" + config.poolSize() + " threads)",
                        () -> new ThreadPoolFlightHotelAggregator(config.poolSize())),
                new Approach("CompletableFuture (" + config.poolSize() + " threads)",
                        () -> new CompletableFutureFlightHotelAggregator(config.poolSize())),
                new Approach("Virtual Threads",
                        VirtualThreadFlightHotelAggregator::new));

        List<BenchmarkResult> results = new ArrayList<>();
        for (Approach approach : approaches) {
            System.out.printf("%n>>> %s: warm-up %d + execution %d requests...%n",
                    approach.name(), config.warmup(), config.requests());
            try (AbstractFlightHotelAggregator aggregator = approach.factory().get()) {
                BenchmarkResult result = runner.run(approach.name(), aggregator);
                results.add(result);
                printDetails(result);
            }
        }

        printComparison(results);
    }

    private record Approach(String name, Supplier<AbstractFlightHotelAggregator> factory) {
    }

    private static void printHeader(BenchmarkConfig config) {
        Runtime runtime = Runtime.getRuntime();
        System.out.println("=".repeat(100));
        System.out.println("Flight & Hotel aggregator: performance benchmark (variant 0)");
        System.out.println("=".repeat(100));
        System.out.printf("JVM:            %s %s%n", System.getProperty("java.vm.name"), Runtime.version());
        System.out.printf("CPU cores:      %d%n", runtime.availableProcessors());
        System.out.printf("Max heap:       %d MB%n", runtime.maxMemory() / (1024 * 1024));
        System.out.printf("Warm-up:        %d requests%n", config.warmup());
        System.out.printf("Execution:      %d concurrent requests (3 providers each, 200-800 ms, 15%% failures)%n",
                config.requests());
        System.out.printf("Platform pool:  %d threads (ThreadPool / CompletableFuture)%n", config.poolSize());
    }

    private static void printDetails(BenchmarkResult r) {
        System.out.printf(Locale.ROOT, "    Total time:            %,d ms%n", r.totalTimeMs());
        System.out.printf(Locale.ROOT, "    Throughput:            %,.1f ops/sec%n", r.throughputOpsPerSec());
        System.out.printf(Locale.ROOT, "    Latency p50/p95/p99:   %,.1f / %,.1f / %,.1f ms (max %,.1f ms)%n",
                r.latency().p50Ms(), r.latency().p95Ms(), r.latency().p99Ms(), r.latency().maxMs());
        System.out.printf(Locale.ROOT, "    Peak platform threads: %d%n", r.peakPlatformThreads());
        System.out.printf(Locale.ROOT, "    Heap usage:            %d MB (peak %d MB)%n",
                r.heapUsedMb(), r.peakHeapUsedMb());
        System.out.printf(Locale.ROOT, "    Avg offers / result:   %.2f, empty results: %d, failed requests: %d%n",
                r.averageOffers(), r.emptyResults(), r.failedRequests());
    }

    private static void printComparison(List<BenchmarkResult> results) {
        String format = "| %-34s | %10s | %12s | %9s | %9s | %9s | %11s | %13s |%n";
        String separator = "+" + "-".repeat(36) + "+" + "-".repeat(12) + "+" + "-".repeat(14)
                + "+" + "-".repeat(11) + "+" + "-".repeat(11) + "+" + "-".repeat(11)
                + "+" + "-".repeat(13) + "+" + "-".repeat(15) + "+";

        System.out.println();
        System.out.println("COMPARISON");
        System.out.println(separator);
        System.out.printf(format, "Approach", "Total, ms", "Thr., ops/s", "p50, ms", "p95, ms", "p99, ms",
                "Peak OS thr", "Heap MB (pk)");
        System.out.println(separator);
        for (BenchmarkResult r : results) {
            System.out.printf(Locale.ROOT, format,
                    r.approach(),
                    String.format(Locale.ROOT, "%,d", r.totalTimeMs()),
                    String.format(Locale.ROOT, "%,.1f", r.throughputOpsPerSec()),
                    String.format(Locale.ROOT, "%,.0f", r.latency().p50Ms()),
                    String.format(Locale.ROOT, "%,.0f", r.latency().p95Ms()),
                    String.format(Locale.ROOT, "%,.0f", r.latency().p99Ms()),
                    Integer.toString(r.peakPlatformThreads()),
                    r.heapUsedMb() + " (" + r.peakHeapUsedMb() + ")");
        }
        System.out.println(separator);

        BenchmarkResult baseline = results.getFirst();
        BenchmarkResult virtual = results.getLast();
        System.out.printf(Locale.ROOT, "Virtual Threads vs %s: %.1fx higher throughput, %d vs %d peak OS threads%n",
                baseline.approach(),
                virtual.throughputOpsPerSec() / baseline.throughputOpsPerSec(),
                virtual.peakPlatformThreads(), baseline.peakPlatformThreads());
    }
}
