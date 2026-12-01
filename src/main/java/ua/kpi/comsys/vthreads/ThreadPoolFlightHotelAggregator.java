package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Підхід 1: класична модель на платформних потоках ОС.
 *
 * <p>Виклики провайдерів виконуються у фіксованому пулі {@link ThreadPoolExecutor}
 * з обмеженою кількістю потоків. Потік, що викликав {@link #aggregateOffers(SearchQuery)},
 * блокується в {@code invokeAll}, доки всі три виклики не завершаться.
 *
 * <p>Обмеження моделі: коли одночасних запитів більше, ніж потоків у пулі,
 * задачі стають у чергу, і затримка зростає лінійно. Кожен платформний потік
 * займає окремий стек ОС (~1 МБ).
 *
 * <p>Не можна викликати {@code aggregateOffers} із потоків самого пулу: потік-власник
 * займе місце в пулі й чекатиме на задачі в черзі за собою (deadlock).
 */
public final class ThreadPoolFlightHotelAggregator extends AbstractFlightHotelAggregator {

    /** Розмір пулу за замовчуванням (як у прикладі із завдання). */
    public static final int DEFAULT_POOL_SIZE = 10;

    private final ThreadPoolExecutor executor;

    public ThreadPoolFlightHotelAggregator() {
        this(DEFAULT_POOL_SIZE);
    }

    public ThreadPoolFlightHotelAggregator(int poolSize) {
        this(poolSize, SimulatedTravelProvider.defaultProviders(), new SearchQueryValidator());
    }

    public ThreadPoolFlightHotelAggregator(int poolSize, List<TravelProvider> providers,
                                           SearchQueryValidator validator) {
        super(providers, validator);
        if (poolSize <= 0) {
            throw new IllegalArgumentException("poolSize must be greater than 0");
        }
        this.executor = new ThreadPoolExecutor(
                poolSize, poolSize,
                0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(),
                Thread.ofPlatform().name("tp-provider-", 0).daemon(true).factory());
    }

    @Override
    protected List<TravelOffer> fetchFromAllProviders(SearchQuery query) {
        try {
            // invokeAll блокує викликача, доки всі задачі не завершаться (успішно чи з винятком)
            return mergeSuccessful(executor.invokeAll(providerCalls(query)));
        } catch (InterruptedException e) {
            throw interrupted(e);
        }
    }

    public int poolSize() {
        return executor.getMaximumPoolSize();
    }

    public boolean isClosed() {
        return executor.isTerminated();
    }

    /** Зупиняє пул і чекає завершення вже прийнятих задач. */
    @Override
    public void close() {
        executor.close();
    }
}
