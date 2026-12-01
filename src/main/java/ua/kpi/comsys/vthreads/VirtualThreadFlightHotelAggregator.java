package ua.kpi.comsys.vthreads;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Підхід 3: сучасна модель на віртуальних потоках (Project Loom, Java 21+).
 *
 * <p>На кожен запит створюється власний {@link Executors#newVirtualThreadPerTaskExecutor()}
 * у блоці try-with-resources: кожен виклик провайдера отримує окремий віртуальний потік.
 * Коли віртуальний потік блокується в {@code Thread.sleep} (чи реальному мережевому I/O),
 * JVM знімає його з carrier-потоку, і той обслуговує інші віртуальні потоки.
 * Тому десятки тисяч одночасних запитів не вичерпують потоки ОС.
 *
 * <p>Гарантії відсутності витоків і зависань:
 * <ul>
 *     <li>{@code close()} виконавця (кінець try-with-resources) чекає завершення всіх
 *         підзадач, тому жоден віртуальний потік не «переживає» запит;</li>
 *     <li>{@code invokeAll} із таймаутом скасовує (перериває) провайдерів, які не встигли
 *         відповісти за {@code providerTimeout}. Їхній результат ігнорується, як і при збої.</li>
 * </ul>
 *
 * <p>Клас не містить {@code synchronized}, тому віртуальні потоки не «пінуються» (pinning)
 * до carrier-потоків.
 */
public final class VirtualThreadFlightHotelAggregator extends AbstractFlightHotelAggregator {

    /**
     * Таймаут на опитування провайдерів. Значно більший за максимальну затримку
     * провайдера (800 мс), тому в нормальному режимі не спрацьовує, а лише
     * захищає від «завислого» провайдера.
     */
    public static final Duration DEFAULT_PROVIDER_TIMEOUT = Duration.ofSeconds(2);

    private final Duration providerTimeout;

    public VirtualThreadFlightHotelAggregator() {
        this(SimulatedTravelProvider.defaultProviders(), new SearchQueryValidator(), DEFAULT_PROVIDER_TIMEOUT);
    }

    public VirtualThreadFlightHotelAggregator(List<TravelProvider> providers, SearchQueryValidator validator) {
        this(providers, validator, DEFAULT_PROVIDER_TIMEOUT);
    }

    public VirtualThreadFlightHotelAggregator(List<TravelProvider> providers, SearchQueryValidator validator,
                                              Duration providerTimeout) {
        super(providers, validator);
        if (providerTimeout == null || providerTimeout.isNegative() || providerTimeout.isZero()) {
            throw new IllegalArgumentException("providerTimeout must be positive");
        }
        this.providerTimeout = providerTimeout;
    }

    @Override
    protected List<TravelOffer> fetchFromAllProviders(SearchQuery query) {
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            return mergeSuccessful(
                    executor.invokeAll(providerCalls(query), providerTimeout.toNanos(), TimeUnit.NANOSECONDS));
        } catch (InterruptedException e) {
            throw interrupted(e);
        }
    }

    public Duration providerTimeout() {
        return providerTimeout;
    }
}
