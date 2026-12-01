package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.Objects;

/**
 * Підсумковий результат агрегації пропозицій від усіх провайдерів.
 *
 * @param traceId         ідентифікатор транзакції у форматі {@code "TRACE-FLIGHT-" + UUID}
 * @param query           оригінальний пошуковий запит
 * @param offers          об'єднані пропозиції успішних провайдерів (незмінний список)
 * @param executionTimeMs час виконання агрегації в мілісекундах
 */
public record AggregatedResult(
        String traceId,
        SearchQuery query,
        List<TravelOffer> offers,
        long executionTimeMs
) {

    public AggregatedResult {
        Objects.requireNonNull(traceId, "traceId");
        Objects.requireNonNull(query, "query");
        offers = List.copyOf(offers);
    }
}
