package ua.kpi.comsys.vthreads;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

/**
 * Імітація зовнішнього провайдера з блокуючим мережевим I/O.
 *
 * <p>Кожен виклик:
 * <ol>
 *     <li>блокує потік через {@link Thread#sleep(long)} на випадковий час із діапазону
 *         [{@code minDelayMs}, {@code maxDelayMs}] (за замовчуванням 200–800 мс);</li>
 *     <li>з імовірністю {@code failureProbability} (за замовчуванням 15%) кидає
 *         {@code RuntimeException("Provider timeout")};</li>
 *     <li>інакше генерує від 1 до 3 пропозицій із ціною [50.00, 2500.00] USD
 *         та рейтингом [1.0, 5.0].</li>
 * </ol>
 *
 * <p>Клас не має змінного стану і безпечний для одночасного використання з багатьох потоків.
 */
public final class SimulatedTravelProvider implements TravelProvider {

    public static final long DEFAULT_MIN_DELAY_MS = 200;
    public static final long DEFAULT_MAX_DELAY_MS = 800;
    public static final double DEFAULT_FAILURE_PROBABILITY = 0.15;

    static final long MIN_PRICE_CENTS = 5_000;      // 50.00 USD
    static final long MAX_PRICE_CENTS = 250_000;    // 2500.00 USD
    static final int MIN_RATING_TENTHS = 10;        // 1.0
    static final int MAX_RATING_TENTHS = 50;        // 5.0
    static final int MAX_OFFERS_PER_CALL = 3;

    private final String name;
    private final long minDelayMs;
    private final long maxDelayMs;
    private final double failureProbability;
    private final Supplier<? extends RandomGenerator> randomSupplier;

    public SimulatedTravelProvider(String name, long minDelayMs, long maxDelayMs,
                                   double failureProbability,
                                   Supplier<? extends RandomGenerator> randomSupplier) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Provider name cannot be null or blank");
        }
        if (minDelayMs < 0 || maxDelayMs < minDelayMs) {
            throw new IllegalArgumentException(
                    "Delay range must satisfy 0 <= min <= max, but was [" + minDelayMs + ", " + maxDelayMs + "]");
        }
        if (!(failureProbability >= 0.0 && failureProbability <= 1.0)) {
            throw new IllegalArgumentException(
                    "failureProbability must be in [0, 1], but was " + failureProbability);
        }
        this.name = name;
        this.minDelayMs = minDelayMs;
        this.maxDelayMs = maxDelayMs;
        this.failureProbability = failureProbability;
        this.randomSupplier = Objects.requireNonNull(randomSupplier, "randomSupplier");
    }

    /** Провайдер із параметрами із завдання: затримка 200–800 мс, 15% збоїв. */
    public static SimulatedTravelProvider withDefaults(String name) {
        return new SimulatedTravelProvider(name, DEFAULT_MIN_DELAY_MS, DEFAULT_MAX_DELAY_MS,
                DEFAULT_FAILURE_PROBABILITY, ThreadLocalRandom::current);
    }

    /** Три провайдери із завдання: SkyScanner, Booking, Expedia. */
    public static List<TravelProvider> defaultProviders() {
        return List.of(withDefaults("SkyScanner"), withDefaults("Booking"), withDefaults("Expedia"));
    }

    @Override
    public String name() {
        return name;
    }

    public long minDelayMs() {
        return minDelayMs;
    }

    public long maxDelayMs() {
        return maxDelayMs;
    }

    public double failureProbability() {
        return failureProbability;
    }

    @Override
    public List<TravelOffer> fetchOffers(SearchQuery query) {
        RandomGenerator random = randomSupplier.get();
        simulateNetworkLatency(random.nextLong(minDelayMs, maxDelayMs + 1));

        if (random.nextDouble() < failureProbability) {
            throw new RuntimeException("Provider timeout");
        }

        int count = random.nextInt(1, MAX_OFFERS_PER_CALL + 1);
        List<TravelOffer> offers = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            BigDecimal price = BigDecimal.valueOf(random.nextLong(MIN_PRICE_CENTS, MAX_PRICE_CENTS + 1), 2);
            double rating = random.nextInt(MIN_RATING_TENTHS, MAX_RATING_TENTHS + 1) / 10.0;
            String details = "%s offer #%d: flight %s -> %s on %s + hotel in %s"
                    .formatted(name, i, query.origin(), query.destination(), query.date(), query.destination());
            offers.add(new TravelOffer(name, price, rating, details));
        }
        return List.copyOf(offers);
    }

    private void simulateNetworkLatency(long delayMs) {
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException e) {
            // Відновлюємо прапорець переривання, щоб викликач бачив, що потік скасовано
            Thread.currentThread().interrupt();
            throw new CancellationException(name + " request was cancelled");
        }
    }
}
