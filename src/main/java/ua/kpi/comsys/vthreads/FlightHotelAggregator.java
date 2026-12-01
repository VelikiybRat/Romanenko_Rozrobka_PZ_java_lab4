package ua.kpi.comsys.vthreads;

/**
 * Сервіс агрегації тарифів авіаперельотів та готелів.
 */
public interface FlightHotelAggregator {

    /**
     * Валідує запит, паралельно опитує всіх провайдерів і об'єднує пропозиції
     * тих, що завершилися успішно.
     *
     * @param query пошуковий запит
     * @return агрегований результат
     * @throws IllegalArgumentException якщо запит не проходить валідацію
     */
    AggregatedResult aggregateOffers(SearchQuery query);
}
