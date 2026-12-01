package ua.kpi.comsys.vthreads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.kpi.comsys.vthreads.StubProvider.offerOf;
import static ua.kpi.comsys.vthreads.TestData.VALIDATOR;
import static ua.kpi.comsys.vthreads.TestData.VALID_QUERY;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@DisplayName("CompletableFutureFlightHotelAggregator")
class CompletableFutureFlightHotelAggregatorTest extends AggregatorContractTest {

    @Override
    protected AbstractFlightHotelAggregator newAggregator(List<TravelProvider> providers) {
        return new CompletableFutureFlightHotelAggregator(10, providers, VALIDATOR);
    }

    @Nested
    @DisplayName("специфіка асинхронної моделі")
    class AsyncSpecific {

        @Test
        @Timeout(5)
        @DisplayName("aggregateOffersAsync не блокує викликача і повертає результат у future")
        void asyncCallDoesNotBlock() throws Exception {
            try (CompletableFutureFlightHotelAggregator aggregator = new CompletableFutureFlightHotelAggregator(4,
                    List.of(StubProvider.ok("A", 300), StubProvider.failing("B", 50)), VALIDATOR)) {

                long start = System.nanoTime();
                CompletableFuture<AggregatedResult> future = aggregator.aggregateOffersAsync(VALID_QUERY);
                long callMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

                assertTrue(callMs < 200, "async call should return immediately, but took " + callMs + " ms");
                assertFalse(future.isDone());
                assertEquals(List.of(offerOf("A")), future.get(2, TimeUnit.SECONDS).offers());
            }
        }

        @Test
        @DisplayName("невалідний запит у async-версії -> IllegalArgumentException одразу, а не в future")
        void asyncValidationIsSynchronous() {
            try (CompletableFutureFlightHotelAggregator aggregator =
                         new CompletableFutureFlightHotelAggregator(2, List.of(StubProvider.ok("A", 0)), VALIDATOR)) {
                assertThrows(IllegalArgumentException.class, () -> aggregator.aggregateOffersAsync(null));
            }
        }

        @Test
        @DisplayName("зовнішній виконавець не закривається агрегатором")
        void externalExecutorIsNotClosed() {
            ExecutorService external = Executors.newFixedThreadPool(2);
            try {
                new CompletableFutureFlightHotelAggregator(external, List.of(StubProvider.ok("A", 0)), VALIDATOR)
                        .close();
                assertFalse(external.isShutdown());
            } finally {
                external.close();
            }
        }

        @Test
        @DisplayName("розмір пулу <= 0 або null-виконавець -> IllegalArgumentException")
        void rejectsInvalidExecutor() {
            assertThrows(IllegalArgumentException.class, () -> new CompletableFutureFlightHotelAggregator(0));
            assertThrows(IllegalArgumentException.class, () -> new CompletableFutureFlightHotelAggregator(
                    (ExecutorService) null, List.of(StubProvider.ok("A", 0)), VALIDATOR));
        }
    }
}
