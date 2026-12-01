package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Підхід 2: асинхронна модель на {@link CompletableFuture}.
 *
 * <p>Кожен провайдер запускається через {@code supplyAsync}, збій провайдера
 * перетворюється на порожній список через {@code exceptionally}, а результати
 * комбінуються через {@code CompletableFuture.allOf(...)}. Метод
 * {@link #aggregateOffersAsync(SearchQuery)} повністю неблокуючий для викликача.
 *
 * <p>Обмеження моделі: сам виклик провайдера блокуючий ({@code Thread.sleep}),
 * тому він все одно займає платформний потік виконавця на весь час очікування.
 * Асинхронний ланцюжок не прибирає блокування, а лише переносить його в інший пул.
 * Тому використовується окремий пул, а не {@code ForkJoinPool.commonPool()}
 * (його розмір дорівнює кількості ядер мінус 1, і блокуючі задачі швидко його вичерпали б).
 */
public final class CompletableFutureFlightHotelAggregator extends AbstractFlightHotelAggregator {

    private final ExecutorService executor;
    private final boolean ownsExecutor;

    public CompletableFutureFlightHotelAggregator(int poolSize) {
        this(newPool(poolSize), true, SimulatedTravelProvider.defaultProviders(), new SearchQueryValidator());
    }

    public CompletableFutureFlightHotelAggregator(int poolSize, List<TravelProvider> providers,
                                                  SearchQueryValidator validator) {
        this(newPool(poolSize), true, providers, validator);
    }

    /**
     * Агрегатор на зовнішньому виконавці. Виконавець не закривається методом {@link #close()}.
     */
    public CompletableFutureFlightHotelAggregator(ExecutorService executor, List<TravelProvider> providers,
                                                  SearchQueryValidator validator) {
        this(executor, false, providers, validator);
    }

    private CompletableFutureFlightHotelAggregator(ExecutorService executor, boolean ownsExecutor,
                                                   List<TravelProvider> providers, SearchQueryValidator validator) {
        super(providers, validator);
        if (executor == null) {
            throw new IllegalArgumentException("executor cannot be null");
        }
        this.executor = executor;
        this.ownsExecutor = ownsExecutor;
    }

    private static ExecutorService newPool(int poolSize) {
        if (poolSize <= 0) {
            throw new IllegalArgumentException("poolSize must be greater than 0");
        }
        return Executors.newFixedThreadPool(poolSize,
                Thread.ofPlatform().name("cf-provider-", 0).daemon(true).factory());
    }

    /**
     * Неблокуюча версія агрегації.
     *
     * @throws IllegalArgumentException одразу (а не всередині future), якщо запит некоректний
     */
    public CompletableFuture<AggregatedResult> aggregateOffersAsync(SearchQuery query) {
        long startNanos = System.nanoTime();
        validator.validate(query);
        return fetchAllAsync(query).thenApply(offers -> buildResult(query, offers, startNanos));
    }

    @Override
    protected List<TravelOffer> fetchFromAllProviders(SearchQuery query) {
        return fetchAllAsync(query).join();
    }

    private CompletableFuture<List<TravelOffer>> fetchAllAsync(SearchQuery query) {
        List<CompletableFuture<List<TravelOffer>>> calls = providers.stream()
                .map(provider -> CompletableFuture
                        .supplyAsync(() -> provider.fetchOffers(query), executor)
                        // збій провайдера не ламає весь ланцюжок: його результат ігнорується
                        .exceptionally(failure -> List.of()))
                .toList();

        return CompletableFuture.allOf(calls.toArray(new CompletableFuture<?>[0]))
                .thenApply(allDone -> calls.stream()
                        .map(CompletableFuture::join)   // усі вже завершені, join не блокує
                        .flatMap(List::stream)
                        .toList());
    }

    @Override
    public void close() {
        if (ownsExecutor) {
            executor.close();
        }
    }
}
