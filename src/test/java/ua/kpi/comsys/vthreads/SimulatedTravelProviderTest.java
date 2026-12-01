package ua.kpi.comsys.vthreads;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.kpi.comsys.vthreads.TestData.VALID_QUERY;

import java.math.BigDecimal;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class SimulatedTravelProviderTest {

    private static final BigDecimal MIN_PRICE = new BigDecimal("50.00");
    private static final BigDecimal MAX_PRICE = new BigDecimal("2500.00");

    private static SimulatedTravelProvider instant(String name, double failureProbability, long seed) {
        Random random = new Random(seed);
        return new SimulatedTravelProvider(name, 0, 0, failureProbability, () -> random);
    }

    @Test
    @DisplayName("три провайдери за замовчуванням: SkyScanner, Booking, Expedia з параметрами із завдання")
    void defaultProviders() {
        List<TravelProvider> providers = SimulatedTravelProvider.defaultProviders();

        assertEquals(List.of("SkyScanner", "Booking", "Expedia"),
                providers.stream().map(TravelProvider::name).toList());
        for (TravelProvider provider : providers) {
            SimulatedTravelProvider simulated = (SimulatedTravelProvider) provider;
            assertAll(
                    () -> assertEquals(200, simulated.minDelayMs()),
                    () -> assertEquals(800, simulated.maxDelayMs()),
                    () -> assertEquals(0.15, simulated.failureProbability()));
        }
    }

    @Test
    @DisplayName("пропозиції: 1-3 шт., ціна [50.00, 2500.00] з 2 знаками, рейтинг [1.0, 5.0]")
    void generatedOffersRespectRanges() {
        SimulatedTravelProvider provider = instant("Booking", 0.0, 42);

        for (int i = 0; i < 2_000; i++) {
            List<TravelOffer> offers = provider.fetchOffers(VALID_QUERY);
            assertTrue(offers.size() >= 1 && offers.size() <= 3, "offers count: " + offers.size());
            for (TravelOffer offer : offers) {
                assertAll(
                        () -> assertEquals("Booking", offer.providerName()),
                        () -> assertEquals(2, offer.price().scale()),
                        () -> assertTrue(offer.price().compareTo(MIN_PRICE) >= 0, "price " + offer.price()),
                        () -> assertTrue(offer.price().compareTo(MAX_PRICE) <= 0, "price " + offer.price()),
                        () -> assertTrue(offer.rating() >= 1.0 && offer.rating() <= 5.0, "rating " + offer.rating()),
                        () -> assertTrue(offer.details().contains("KBP -> LHR")));
            }
        }
    }

    @Test
    @DisplayName("з імовірністю 1.0 провайдер кидає RuntimeException(\"Provider timeout\")")
    void alwaysFailing() {
        SimulatedTravelProvider provider = instant("Expedia", 1.0, 1);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> provider.fetchOffers(VALID_QUERY));
        assertEquals("Provider timeout", ex.getMessage());
    }

    @Test
    @DisplayName("з імовірністю 0.0 провайдер ніколи не падає")
    void neverFailing() {
        SimulatedTravelProvider provider = instant("Expedia", 0.0, 1);
        for (int i = 0; i < 1_000; i++) {
            assertFalse(provider.fetchOffers(VALID_QUERY).isEmpty());
        }
    }

    @Test
    @DisplayName("частка збоїв за замовчуванням близька до 15%")
    void failureRateIsAboutFifteenPercent() {
        SimulatedTravelProvider provider = instant("SkyScanner", SimulatedTravelProvider.DEFAULT_FAILURE_PROBABILITY, 7);
        int attempts = 20_000;
        int failures = 0;
        for (int i = 0; i < attempts; i++) {
            try {
                provider.fetchOffers(VALID_QUERY);
            } catch (RuntimeException e) {
                failures++;
            }
        }
        double rate = (double) failures / attempts;
        assertTrue(rate > 0.14 && rate < 0.16, "failure rate: " + rate);
    }

    @Test
    @Timeout(5)
    @DisplayName("виклик блокує потік на час із заданого діапазону")
    void blocksForConfiguredDelay() {
        SimulatedTravelProvider provider =
                new SimulatedTravelProvider("Booking", 100, 150, 0.0, ThreadLocalRandom::current);

        long start = System.nanoTime();
        provider.fetchOffers(VALID_QUERY);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertTrue(elapsedMs >= 100, "elapsed " + elapsedMs + " ms");
    }

    @Test
    @Timeout(5)
    @DisplayName("переривання під час очікування -> CancellationException і збережений прапорець interrupt")
    void interruptionIsPropagated() throws InterruptedException {
        SimulatedTravelProvider provider =
                new SimulatedTravelProvider("Booking", 10_000, 10_000, 0.0, ThreadLocalRandom::current);
        Throwable[] thrown = new Throwable[1];
        boolean[] interruptFlag = new boolean[1];

        Thread worker = Thread.ofVirtual().start(() -> {
            try {
                provider.fetchOffers(VALID_QUERY);
            } catch (Throwable t) {
                thrown[0] = t;
                interruptFlag[0] = Thread.currentThread().isInterrupted();
            }
        });
        Thread.sleep(100);
        worker.interrupt();
        worker.join();

        assertTrue(thrown[0] instanceof CancellationException, "thrown: " + thrown[0]);
        assertTrue(interruptFlag[0]);
    }

    @Test
    @DisplayName("конструктор валідує параметри")
    void constructorValidation() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SimulatedTravelProvider(null, 0, 0, 0.1, ThreadLocalRandom::current)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SimulatedTravelProvider(" ", 0, 0, 0.1, ThreadLocalRandom::current)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SimulatedTravelProvider("X", -1, 0, 0.1, ThreadLocalRandom::current)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SimulatedTravelProvider("X", 10, 5, 0.1, ThreadLocalRandom::current)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SimulatedTravelProvider("X", 0, 0, -0.1, ThreadLocalRandom::current)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SimulatedTravelProvider("X", 0, 0, 1.1, ThreadLocalRandom::current)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SimulatedTravelProvider("X", 0, 0, Double.NaN, ThreadLocalRandom::current)),
                () -> assertThrows(NullPointerException.class,
                        () -> new SimulatedTravelProvider("X", 0, 0, 0.1, null)));
    }
}
