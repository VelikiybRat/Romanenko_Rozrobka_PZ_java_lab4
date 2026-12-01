package ua.kpi.comsys.vthreads;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.kpi.comsys.vthreads.TestData.TODAY;
import static ua.kpi.comsys.vthreads.TestData.VALIDATOR;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class BenchmarkTest {

    @Nested
    @DisplayName("LatencyStatistics")
    class Latency {

        @Test
        @DisplayName("перцентилі nearest-rank для 1..100 мс")
        void percentilesOfOneToHundred() {
            long[] nanos = new long[100];
            for (int i = 0; i < 100; i++) {
                nanos[99 - i] = (i + 1) * 1_000_000L; // у зворотному порядку: метод має відсортувати
            }
            LatencyStatistics stats = LatencyStatistics.fromNanos(nanos);
            assertAll(
                    () -> assertEquals(50.0, stats.p50Ms()),
                    () -> assertEquals(95.0, stats.p95Ms()),
                    () -> assertEquals(99.0, stats.p99Ms()),
                    () -> assertEquals(100.0, stats.maxMs()));
        }

        @Test
        @DisplayName("один вимір — усі перцентилі рівні йому; вхідний масив не змінюється")
        void singleValue() {
            long[] nanos = {7_500_000L};
            LatencyStatistics stats = LatencyStatistics.fromNanos(nanos);
            assertEquals(new LatencyStatistics(7.5, 7.5, 7.5, 7.5), stats);
            assertEquals(7_500_000L, nanos[0]);
        }

        @Test
        @DisplayName("порожній або null масив -> IllegalArgumentException")
        void rejectsEmpty() {
            assertThrows(IllegalArgumentException.class, () -> LatencyStatistics.fromNanos(new long[0]));
            assertThrows(IllegalArgumentException.class, () -> LatencyStatistics.fromNanos(null));
        }
    }

    @Nested
    @DisplayName("BenchmarkConfig")
    class Config {

        @Test
        @DisplayName("значення за замовчуванням: 10 000 запитів, 1 000 прогріву")
        void defaults() {
            assertEquals(new BenchmarkConfig(10_000, 1_000, 200), BenchmarkConfig.parse());
            assertEquals(BenchmarkConfig.defaults(), BenchmarkConfig.parse());
        }

        @Test
        @DisplayName("розбирає --requests, --warmup, --pool-size")
        void parsesArguments() {
            assertEquals(new BenchmarkConfig(500, 50, 10),
                    BenchmarkConfig.parse("--requests=500", "--warmup=50", "--pool-size=10"));
        }

        @Test
        @DisplayName("некоректні аргументи -> IllegalArgumentException")
        void rejectsInvalidArguments() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.parse("--requests")),
                    () -> assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.parse("--foo=1")),
                    () -> assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.parse("--requests=abc")),
                    () -> assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.parse("--requests=0")),
                    () -> assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.parse("--warmup=-1")),
                    () -> assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.parse("--pool-size=0")));
        }
    }

    @Nested
    @DisplayName("BenchmarkRunner")
    class Runner {

        @Test
        @Timeout(10)
        @DisplayName("збирає всі метрики для невеликого прогону")
        void collectsMetrics() {
            BenchmarkRunner runner = new BenchmarkRunner(20, 300);
            BenchmarkResult result;
            try (VirtualThreadFlightHotelAggregator aggregator = new VirtualThreadFlightHotelAggregator(
                    List.of(StubProvider.ok("A", 20), StubProvider.ok("B", 20)), VALIDATOR)) {
                result = runner.run("VT", aggregator);
            }

            assertAll(
                    () -> assertEquals("VT", result.approach()),
                    () -> assertEquals(300, result.requests()),
                    () -> assertEquals(0, result.failedRequests()),
                    () -> assertEquals(0, result.emptyResults()),
                    () -> assertEquals(2.0, result.averageOffers()),
                    () -> assertTrue(result.throughputOpsPerSec() > 0),
                    () -> assertTrue(result.latency().p50Ms() >= 20, "p50 " + result.latency().p50Ms()),
                    () -> assertTrue(result.latency().p50Ms() <= result.latency().p95Ms()),
                    () -> assertTrue(result.latency().p95Ms() <= result.latency().p99Ms()),
                    () -> assertTrue(result.peakPlatformThreads() > 0),
                    () -> assertTrue(result.peakHeapUsedMb() >= result.heapUsedMb()));
        }

        @Test
        @Timeout(10)
        @DisplayName("рахує запити, що завершилися винятком")
        void countsFailedRequests() {
            FlightHotelAggregator broken = query -> {
                throw new IllegalStateException("boom");
            };
            BenchmarkResult result = new BenchmarkRunner(0, 50).run("broken", broken);
            assertEquals(50, result.failedRequests());
        }

        @Test
        @Timeout(30)
        @DisplayName("PerformanceBenchmarkMain виконує всі три підходи і друкує порівняльний звіт")
        void mainRunsAllApproaches() {
            PrintStream originalOut = System.out;
            ByteArrayOutputStream captured = new ByteArrayOutputStream();
            try {
                System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
                PerformanceBenchmarkMain.main(new String[]{"--requests=9", "--warmup=3", "--pool-size=27"});
            } finally {
                System.setOut(originalOut);
            }
            String report = captured.toString(StandardCharsets.UTF_8);
            assertAll(
                    () -> assertTrue(report.contains("ThreadPoolExecutor (27 threads)"), report),
                    () -> assertTrue(report.contains("CompletableFuture (27 threads)"), report),
                    () -> assertTrue(report.contains("Virtual Threads"), report),
                    () -> assertTrue(report.contains("COMPARISON"), report),
                    () -> assertTrue(report.contains("higher throughput"), report));
        }

        @Test
        @DisplayName("тестові запити валідні для поточної дати")
        void sampleQueriesAreValid() {
            for (SearchQuery query : BenchmarkRunner.sampleQueries(TODAY)) {
                VALIDATOR.validate(query);
            }
        }

        @Test
        @DisplayName("некоректні параметри -> IllegalArgumentException")
        void rejectsInvalidParameters() {
            assertThrows(IllegalArgumentException.class, () -> new BenchmarkRunner(-1, 10));
            assertThrows(IllegalArgumentException.class, () -> new BenchmarkRunner(0, 0));
        }
    }
}
