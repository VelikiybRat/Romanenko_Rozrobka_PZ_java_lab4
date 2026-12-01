package ua.kpi.comsys.vthreads;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.kpi.comsys.vthreads.StubProvider.offerOf;
import static ua.kpi.comsys.vthreads.TestData.VALIDATOR;
import static ua.kpi.comsys.vthreads.TestData.VALID_QUERY;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@DisplayName("VirtualThreadFlightHotelAggregator")
class VirtualThreadFlightHotelAggregatorTest extends AggregatorContractTest {

    @Override
    protected AbstractFlightHotelAggregator newAggregator(List<TravelProvider> providers) {
        return new VirtualThreadFlightHotelAggregator(providers, VALIDATOR);
    }

    @Nested
    @DisplayName("специфіка віртуальних потоків")
    class VirtualSpecific {

        @Test
        @Timeout(5)
        @DisplayName("провайдери виконуються саме у віртуальних потоках")
        void providersRunOnVirtualThreads() {
            StubProvider provider = StubProvider.ok("A", 0);
            new VirtualThreadFlightHotelAggregator(List.of(provider), VALIDATOR).aggregateOffers(VALID_QUERY);
            assertTrue(provider.ranOnVirtualThread());
        }

        @Test
        @Timeout(5)
        @DisplayName("«завислий» провайдер скасовується за таймаутом і переривається — без зависання та витоку")
        void hangingProviderIsCancelled() throws InterruptedException {
            StubProvider fast = StubProvider.ok("Fast", 50);
            StubProvider hanging = StubProvider.ok("Hanging", 60_000);
            VirtualThreadFlightHotelAggregator aggregator = new VirtualThreadFlightHotelAggregator(
                    List.of(fast, hanging), VALIDATOR, Duration.ofMillis(300));

            AggregatedResult result = aggregator.aggregateOffers(VALID_QUERY);

            assertAll(
                    () -> assertEquals(List.of(offerOf("Fast")), result.offers()),
                    () -> assertTrue(result.executionTimeMs() < 2_000, "time " + result.executionTimeMs()),
                    // потік завислого провайдера справді перервано, а не залишено висіти у фоні
                    () -> assertTrue(hanging.interruptedLatch().await(1, TimeUnit.SECONDS)));
        }

        @Test
        @Timeout(15)
        @DisplayName("5 000 одночасних запитів (15 000 блокуючих викликів) без росту кількості потоків ОС")
        void scalesWithoutPlatformThreads() throws Exception {
            VirtualThreadFlightHotelAggregator aggregator = new VirtualThreadFlightHotelAggregator(
                    List.of(StubProvider.ok("A", 300), StubProvider.ok("B", 300), StubProvider.ok("C", 300)),
                    VALIDATOR);
            ThreadMXBean threads = ManagementFactory.getThreadMXBean();
            int platformThreadsBefore = threads.getThreadCount();
            threads.resetPeakThreadCount();

            int requests = 5_000;
            List<Future<AggregatedResult>> futures = new ArrayList<>(requests);
            long start = System.nanoTime();
            try (ExecutorService client = Executors.newVirtualThreadPerTaskExecutor()) {
                for (int i = 0; i < requests; i++) {
                    futures.add(client.submit(() -> aggregator.aggregateOffers(VALID_QUERY)));
                }
            }
            long totalMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

            for (Future<AggregatedResult> future : futures) {
                assertEquals(3, future.get().offers().size());
            }
            int extraPlatformThreads = threads.getPeakThreadCount() - platformThreadsBefore;
            int carrierLimit = Runtime.getRuntime().availableProcessors() + 16;
            assertAll(
                    // на платформних потоках (пул на 10) це зайняло б 15 000 * 0.3 с / 10 = 450 с
                    () -> assertTrue(totalMs < 10_000, "total " + totalMs + " ms"),
                    // додаткові потоки ОС — лише carrier-потоки планувальника, а не по одному на запит
                    () -> assertTrue(extraPlatformThreads <= carrierLimit,
                            "extra platform threads: " + extraPlatformThreads));
        }

        @Test
        @DisplayName("таймаут має бути додатним")
        void rejectsNonPositiveTimeout() {
            List<TravelProvider> providers = List.of(StubProvider.ok("A", 0));
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new VirtualThreadFlightHotelAggregator(providers, VALIDATOR, null)),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new VirtualThreadFlightHotelAggregator(providers, VALIDATOR, Duration.ZERO)),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new VirtualThreadFlightHotelAggregator(providers, VALIDATOR, Duration.ofMillis(-1))));
        }

        @Test
        @DisplayName("конструктор за замовчуванням: провайдери із завдання і таймаут 2 с")
        void defaultConstructor() {
            VirtualThreadFlightHotelAggregator aggregator = new VirtualThreadFlightHotelAggregator();
            assertEquals(Duration.ofSeconds(2), aggregator.providerTimeout());
        }
    }
}
