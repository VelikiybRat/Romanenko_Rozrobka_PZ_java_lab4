package ua.kpi.comsys.vthreads;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.kpi.comsys.vthreads.StubProvider.offerOf;
import static ua.kpi.comsys.vthreads.TestData.TODAY;
import static ua.kpi.comsys.vthreads.TestData.VALID_QUERY;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Спільний контракт {@link FlightHotelAggregator}: однакові вимоги до бізнес-логіки
 * для всіх трьох реалізацій. Кожна реалізація має свій підклас цього тесту.
 */
abstract class AggregatorContractTest {

    private static final Pattern TRACE_ID = Pattern.compile(
            "TRACE-FLIGHT-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private final List<AbstractFlightHotelAggregator> created = new ArrayList<>();

    /** Створює агрегатор, що працює з переданими провайдерами і фіксованою датою. */
    protected abstract AbstractFlightHotelAggregator newAggregator(List<TravelProvider> providers);

    protected final AbstractFlightHotelAggregator aggregator(TravelProvider... providers) {
        AbstractFlightHotelAggregator aggregator = newAggregator(List.of(providers));
        created.add(aggregator);
        return aggregator;
    }

    @AfterEach
    void closeAggregators() {
        created.forEach(AbstractFlightHotelAggregator::close);
    }

    @Test
    @Timeout(5)
    @DisplayName("об'єднує пропозиції всіх успішних провайдерів у порядку провайдерів")
    void mergesOffersFromAllProviders() {
        AggregatedResult result = aggregator(
                StubProvider.ok("SkyScanner", 10),
                StubProvider.ok("Booking", 10),
                StubProvider.ok("Expedia", 10)).aggregateOffers(VALID_QUERY);

        assertEquals(List.of(offerOf("SkyScanner"), offerOf("Booking"), offerOf("Expedia")), result.offers());
    }

    @Test
    @Timeout(5)
    @DisplayName("формує traceId формату TRACE-FLIGHT-<UUID>, зберігає оригінальний запит і час")
    void buildsResultMetadata() {
        AggregatedResult result = aggregator(StubProvider.ok("SkyScanner", 50)).aggregateOffers(VALID_QUERY);

        assertAll(
                () -> assertTrue(TRACE_ID.matcher(result.traceId()).matches(), result.traceId()),
                () -> assertSame(VALID_QUERY, result.query()),
                () -> assertTrue(result.executionTimeMs() >= 50, "time " + result.executionTimeMs()));
    }

    @Test
    @Timeout(5)
    @DisplayName("кожен виклик отримує новий traceId")
    void traceIdsAreUnique() {
        AbstractFlightHotelAggregator aggregator = aggregator(StubProvider.ok("SkyScanner", 0));
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            ids.add(aggregator.aggregateOffers(VALID_QUERY).traceId());
        }
        assertEquals(100, ids.size());
    }

    @Test
    @Timeout(5)
    @DisplayName("результат провайдера, що впав, ігнорується")
    void failedProviderIsIgnored() {
        AggregatedResult result = aggregator(
                StubProvider.ok("SkyScanner", 10),
                StubProvider.failing("Booking", 10),
                StubProvider.ok("Expedia", 10)).aggregateOffers(VALID_QUERY);

        assertEquals(List.of(offerOf("SkyScanner"), offerOf("Expedia")), result.offers());
    }

    @Test
    @Timeout(5)
    @DisplayName("якщо впали всі провайдери, повертається результат із порожнім списком")
    void allProvidersFailed() {
        AggregatedResult result = aggregator(
                StubProvider.failing("SkyScanner", 0),
                StubProvider.failing("Booking", 0),
                StubProvider.failing("Expedia", 0)).aggregateOffers(VALID_QUERY);

        assertAll(
                () -> assertTrue(result.offers().isEmpty()),
                () -> assertTrue(TRACE_ID.matcher(result.traceId()).matches()));
    }

    @Test
    @Timeout(5)
    @DisplayName("список пропозицій у результаті незмінний")
    void offersAreUnmodifiable() {
        AggregatedResult result = aggregator(StubProvider.ok("SkyScanner", 0)).aggregateOffers(VALID_QUERY);
        assertThrows(UnsupportedOperationException.class, () -> result.offers().add(offerOf("X")));
    }

    @Test
    @Timeout(5)
    @DisplayName("провайдери опитуються паралельно: час ≈ найповільніший, а не сума")
    void providersAreCalledInParallel() {
        AggregatedResult result = aggregator(
                StubProvider.ok("SkyScanner", 400),
                StubProvider.ok("Booking", 400),
                StubProvider.ok("Expedia", 400)).aggregateOffers(VALID_QUERY);

        assertTrue(result.executionTimeMs() >= 400, "time " + result.executionTimeMs());
        assertTrue(result.executionTimeMs() < 1_000,
                "sequential execution would take 1200 ms, but was " + result.executionTimeMs());
    }

    @Test
    @Timeout(5)
    @DisplayName("невалідний запит -> IllegalArgumentException, провайдери не викликаються")
    void invalidQueryIsRejectedBeforeCallingProviders() {
        StubProvider provider = StubProvider.ok("SkyScanner", 0);
        AbstractFlightHotelAggregator aggregator = aggregator(provider);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> aggregator.aggregateOffers(null)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> aggregator.aggregateOffers(new SearchQuery("kbp", "LHR", TODAY))),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> aggregator.aggregateOffers(new SearchQuery("KBP", "KBP", TODAY))),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> aggregator.aggregateOffers(new SearchQuery("KBP", "LHR", TODAY.minusDays(1)))));
        assertEquals(0, provider.calls());
    }

    @Test
    @Timeout(10)
    @DisplayName("коректно обробляє багато одночасних запитів")
    void handlesConcurrentRequests() throws Exception {
        StubProvider sky = StubProvider.ok("SkyScanner", 20);
        StubProvider booking = StubProvider.failing("Booking", 20);
        AbstractFlightHotelAggregator aggregator = aggregator(sky, booking);
        int requests = 200;

        List<Future<AggregatedResult>> futures = new ArrayList<>();
        try (ExecutorService client = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < requests; i++) {
                futures.add(client.submit(() -> aggregator.aggregateOffers(VALID_QUERY)));
            }
        }

        Set<String> traceIds = new HashSet<>();
        for (Future<AggregatedResult> future : futures) {
            AggregatedResult result = future.get();
            assertEquals(List.of(offerOf("SkyScanner")), result.offers());
            traceIds.add(result.traceId());
        }
        assertAll(
                () -> assertEquals(requests, traceIds.size()),
                () -> assertEquals(requests, sky.calls()),
                () -> assertEquals(requests, booking.calls()));
    }

    @Test
    @DisplayName("конструктор відхиляє порожній список провайдерів і null")
    void rejectsInvalidProviders() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> newAggregator(List.of())),
                () -> assertThrows(IllegalArgumentException.class, () -> newAggregator(null)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> newAggregator(Arrays.asList(StubProvider.ok("A", 0), null))));
    }
}
