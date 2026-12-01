package ua.kpi.comsys.vthreads;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Детермінований провайдер для тестів: фіксована затримка, фіксований результат або збій.
 * Фіксує кількість викликів, чи був потік віртуальним і чи було його перервано.
 */
final class StubProvider implements TravelProvider {

    private final String name;
    private final long delayMs;
    private final boolean fails;
    private final AtomicInteger calls = new AtomicInteger();
    private final CountDownLatch interrupted = new CountDownLatch(1);
    private volatile boolean ranOnVirtualThread;

    private StubProvider(String name, long delayMs, boolean fails) {
        this.name = name;
        this.delayMs = delayMs;
        this.fails = fails;
    }

    static StubProvider ok(String name, long delayMs) {
        return new StubProvider(name, delayMs, false);
    }

    static StubProvider failing(String name, long delayMs) {
        return new StubProvider(name, delayMs, true);
    }

    static TravelOffer offerOf(String providerName) {
        return new TravelOffer(providerName, new BigDecimal("100.00"), 4.5, providerName + " offer");
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public List<TravelOffer> fetchOffers(SearchQuery query) {
        calls.incrementAndGet();
        ranOnVirtualThread = Thread.currentThread().isVirtual();
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException e) {
            interrupted.countDown();
            Thread.currentThread().interrupt();
            throw new CancellationException(name + " cancelled");
        }
        if (fails) {
            throw new RuntimeException("Provider timeout");
        }
        return List.of(offerOf(name));
    }

    int calls() {
        return calls.get();
    }

    boolean ranOnVirtualThread() {
        return ranOnVirtualThread;
    }

    CountDownLatch interruptedLatch() {
        return interrupted;
    }
}
