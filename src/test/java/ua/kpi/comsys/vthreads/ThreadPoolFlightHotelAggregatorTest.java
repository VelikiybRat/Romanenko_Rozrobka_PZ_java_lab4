package ua.kpi.comsys.vthreads;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.kpi.comsys.vthreads.TestData.VALIDATOR;
import static ua.kpi.comsys.vthreads.TestData.VALID_QUERY;

import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("ThreadPoolFlightHotelAggregator")
class ThreadPoolFlightHotelAggregatorTest extends AggregatorContractTest {

    @Override
    protected AbstractFlightHotelAggregator newAggregator(List<TravelProvider> providers) {
        return new ThreadPoolFlightHotelAggregator(10, providers, VALIDATOR);
    }

    @Nested
    @DisplayName("специфіка пулу платформних потоків")
    class PoolSpecific {

        @Test
        @DisplayName("розмір пулу за замовчуванням — 10 потоків")
        void defaultPoolSize() {
            try (ThreadPoolFlightHotelAggregator aggregator = new ThreadPoolFlightHotelAggregator()) {
                assertEquals(10, aggregator.poolSize());
            }
        }

        @ParameterizedTest(name = "poolSize = {0}")
        @ValueSource(ints = {0, -1})
        @DisplayName("розмір пулу <= 0 -> IllegalArgumentException")
        void rejectsNonPositivePoolSize(int poolSize) {
            assertThrows(IllegalArgumentException.class, () -> new ThreadPoolFlightHotelAggregator(poolSize));
        }

        @Test
        @Timeout(5)
        @DisplayName("пул з 1 потоку виконує виклики послідовно — обмеження платформних потоків")
        void singleThreadPoolSerializesCalls() {
            try (ThreadPoolFlightHotelAggregator aggregator = new ThreadPoolFlightHotelAggregator(1,
                    List.of(StubProvider.ok("A", 200), StubProvider.ok("B", 200), StubProvider.ok("C", 200)),
                    VALIDATOR)) {
                long time = aggregator.aggregateOffers(VALID_QUERY).executionTimeMs();
                assertTrue(time >= 600, "with 1 thread calls must run one by one, but took " + time + " ms");
            }
        }

        @Test
        @Timeout(5)
        @DisplayName("close() зупиняє пул; після цього нові запити відхиляються")
        void closeShutsDownPool() {
            ThreadPoolFlightHotelAggregator aggregator =
                    new ThreadPoolFlightHotelAggregator(2, List.of(StubProvider.ok("A", 10)), VALIDATOR);
            aggregator.aggregateOffers(VALID_QUERY);
            assertFalse(aggregator.isClosed());

            aggregator.close();

            assertAll(
                    () -> assertTrue(aggregator.isClosed()),
                    () -> assertThrows(RejectedExecutionException.class,
                            () -> aggregator.aggregateOffers(VALID_QUERY)));
        }
    }
}
