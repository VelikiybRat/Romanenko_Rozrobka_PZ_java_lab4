package ua.kpi.comsys.vthreads;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Проводить навантажувальний тест одного агрегатора.
 *
 * <p>Алгоритм:
 * <ol>
 *     <li><b>Warm-up:</b> {@code warmupRequests} одночасних запитів для прогріву JIT
 *         (метрики не фіксуються);</li>
 *     <li>скидання піку потоків ({@code resetPeakThreadCount}), {@code System.gc()};</li>
 *     <li><b>Execution:</b> {@code measuredRequests} одночасних запитів із заміром
 *         затримки кожного;</li>
 *     <li>фіксація throughput, p50/p95/p99, піку платформних потоків і heap.</li>
 * </ol>
 *
 * <p>Клієнт, що генерує навантаження, однаковий для всіх підходів: кожен запит
 * надсилається з окремого віртуального потоку. Так клієнт не стає вузьким місцем
 * і не додає платформних потоків, а різниця в метриках визначається лише
 * внутрішньою моделлю агрегатора.
 */
public final class BenchmarkRunner {

    private static final long BYTES_PER_MB = 1024 * 1024;
    private static final long HEAP_SAMPLING_INTERVAL_MS = 10;

    private final int warmupRequests;
    private final int measuredRequests;
    private final List<SearchQuery> queries;

    public BenchmarkRunner(int warmupRequests, int measuredRequests) {
        if (warmupRequests < 0) {
            throw new IllegalArgumentException("warmupRequests must not be negative");
        }
        if (measuredRequests <= 0) {
            throw new IllegalArgumentException("measuredRequests must be greater than 0");
        }
        this.warmupRequests = warmupRequests;
        this.measuredRequests = measuredRequests;
        this.queries = sampleQueries(LocalDate.now());
    }

    public BenchmarkResult run(String approach, FlightHotelAggregator aggregator) {
        if (warmupRequests > 0) {
            executeConcurrently(aggregator, warmupRequests);
        }

        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        System.gc();
        threads.resetPeakThreadCount();
        HeapSampler heapSampler = HeapSampler.start();

        long startNanos = System.nanoTime();
        List<RequestOutcome> outcomes = executeConcurrently(aggregator, measuredRequests);
        long totalNanos = System.nanoTime() - startNanos;

        long heapUsedMb = usedHeapMb();
        long peakHeapUsedMb = Math.max(heapSampler.stopAndGetPeakMb(), heapUsedMb);
        int peakPlatformThreads = threads.getPeakThreadCount();

        return summarize(approach, outcomes, totalNanos, peakPlatformThreads, heapUsedMb, peakHeapUsedMb);
    }

    private BenchmarkResult summarize(String approach, List<RequestOutcome> outcomes, long totalNanos,
                                      int peakPlatformThreads, long heapUsedMb, long peakHeapUsedMb) {
        long[] latencies = outcomes.stream()
                .filter(RequestOutcome::succeeded)
                .mapToLong(RequestOutcome::latencyNanos)
                .toArray();
        int failed = (int) outcomes.stream().filter(outcome -> !outcome.succeeded()).count();
        int empty = (int) outcomes.stream()
                .filter(outcome -> outcome.succeeded() && outcome.offers() == 0)
                .count();
        double averageOffers = outcomes.stream()
                .filter(RequestOutcome::succeeded)
                .mapToInt(RequestOutcome::offers)
                .average()
                .orElse(0.0);

        double totalSeconds = totalNanos / 1_000_000_000.0;
        LatencyStatistics latency = latencies.length == 0
                ? new LatencyStatistics(0, 0, 0, 0)
                : LatencyStatistics.fromNanos(latencies);

        return new BenchmarkResult(approach, outcomes.size(), TimeUnit.NANOSECONDS.toMillis(totalNanos),
                outcomes.size() / totalSeconds, latency, peakPlatformThreads, heapUsedMb, peakHeapUsedMb,
                failed, averageOffers, empty);
    }

    /**
     * Надсилає {@code count} запитів одночасно (кожен у своєму віртуальному потоці)
     * і чекає на всі.
     */
    private List<RequestOutcome> executeConcurrently(FlightHotelAggregator aggregator, int count) {
        List<Future<RequestOutcome>> futures = new ArrayList<>(count);
        try (ExecutorService client = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < count; i++) {
                SearchQuery query = queries.get(i % queries.size());
                futures.add(client.submit(() -> timedRequest(aggregator, query)));
            }
        } // close() чекає завершення всіх запитів

        List<RequestOutcome> outcomes = new ArrayList<>(count);
        for (Future<RequestOutcome> future : futures) {
            outcomes.add(future.state() == Future.State.SUCCESS
                    ? future.resultNow()
                    : RequestOutcome.FAILED);
        }
        return outcomes;
    }

    private static RequestOutcome timedRequest(FlightHotelAggregator aggregator, SearchQuery query) {
        long start = System.nanoTime();
        AggregatedResult result = aggregator.aggregateOffers(query);
        return new RequestOutcome(true, System.nanoTime() - start, result.offers().size());
    }

    static long usedHeapMb() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) / BYTES_PER_MB;
    }

    static List<SearchQuery> sampleQueries(LocalDate today) {
        String[][] routes = {
                {"KBP", "LHR"}, {"LHR", "JFK"}, {"JFK", "CDG"}, {"CDG", "FRA"}, {"FRA", "KBP"},
                {"KBP", "CDG"}, {"LHR", "FRA"}, {"JFK", "KBP"}
        };
        List<SearchQuery> result = new ArrayList<>(routes.length);
        for (int i = 0; i < routes.length; i++) {
            result.add(new SearchQuery(routes[i][0], routes[i][1], today.plusDays(7L * (i + 1))));
        }
        return List.copyOf(result);
    }

    private record RequestOutcome(boolean succeeded, long latencyNanos, int offers) {
        static final RequestOutcome FAILED = new RequestOutcome(false, 0, 0);
    }

    /** Періодично заміряє використану heap-пам'ять у фоновому віртуальному потоці. */
    private static final class HeapSampler {

        private final AtomicLong peakMb = new AtomicLong();
        private volatile boolean running = true;
        private final Thread thread;

        private HeapSampler() {
            this.thread = Thread.ofVirtual().name("heap-sampler").unstarted(this::sampleLoop);
        }

        static HeapSampler start() {
            HeapSampler sampler = new HeapSampler();
            sampler.thread.start();
            return sampler;
        }

        private void sampleLoop() {
            while (running) {
                peakMb.accumulateAndGet(usedHeapMb(), Math::max);
                try {
                    Thread.sleep(HEAP_SAMPLING_INTERVAL_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }

        long stopAndGetPeakMb() {
            running = false;
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return peakMb.get();
        }
    }
}
