package ua.kpi.comsys.vthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Спільна частина трьох реалізацій: валідація (крок 1), заміри часу та формування
 * результату (крок 5). Самі реалізації відрізняються лише тим, як вони паралельно
 * опитують провайдерів (кроки 2–4): {@link #fetchFromAllProviders(SearchQuery)}.
 */
public abstract class AbstractFlightHotelAggregator implements FlightHotelAggregator, AutoCloseable {

    /** Префікс ідентифікатора транзакції. */
    public static final String TRACE_ID_PREFIX = "TRACE-FLIGHT-";

    protected final List<TravelProvider> providers;
    protected final SearchQueryValidator validator;

    protected AbstractFlightHotelAggregator(List<TravelProvider> providers, SearchQueryValidator validator) {
        if (providers == null || providers.isEmpty()) {
            throw new IllegalArgumentException("providers cannot be null or empty");
        }
        if (providers.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("providers cannot contain null");
        }
        if (validator == null) {
            throw new IllegalArgumentException("validator cannot be null");
        }
        this.providers = List.copyOf(providers);
        this.validator = validator;
    }

    @Override
    public final AggregatedResult aggregateOffers(SearchQuery query) {
        long startNanos = System.nanoTime();
        validator.validate(query);
        List<TravelOffer> offers = fetchFromAllProviders(query);
        return buildResult(query, offers, startNanos);
    }

    /**
     * Паралельно опитує всіх провайдерів і повертає об'єднані пропозиції тих,
     * що завершилися успішно. Пропозиції йдуть у порядку провайдерів.
     */
    protected abstract List<TravelOffer> fetchFromAllProviders(SearchQuery query);

    /** Звільняє ресурси реалізації. За замовчуванням нічого не робить. */
    @Override
    public void close() {
    }

    /** Задачі виклику провайдерів у порядку списку провайдерів. */
    protected final List<Callable<List<TravelOffer>>> providerCalls(SearchQuery query) {
        return providers.stream()
                .<Callable<List<TravelOffer>>>map(provider -> () -> provider.fetchOffers(query))
                .toList();
    }

    /**
     * Об'єднує результати завершених задач. Задачі, що впали з винятком або були
     * скасовані, ігноруються (крок 4 завдання).
     */
    protected static List<TravelOffer> mergeSuccessful(List<? extends Future<List<TravelOffer>>> futures) {
        List<TravelOffer> merged = new ArrayList<>();
        for (Future<List<TravelOffer>> future : futures) {
            if (future.state() == Future.State.SUCCESS) {
                merged.addAll(future.resultNow());
            }
        }
        return merged;
    }

    protected static AggregatedResult buildResult(SearchQuery query, List<TravelOffer> offers, long startNanos) {
        long executionTimeMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
        return new AggregatedResult(TRACE_ID_PREFIX + UUID.randomUUID(), query, offers, executionTimeMs);
    }

    /** Перериває поточну операцію з відновленням прапорця переривання. */
    protected static IllegalStateException interrupted(InterruptedException cause) {
        Thread.currentThread().interrupt();
        return new IllegalStateException("Aggregation was interrupted", cause);
    }
}
