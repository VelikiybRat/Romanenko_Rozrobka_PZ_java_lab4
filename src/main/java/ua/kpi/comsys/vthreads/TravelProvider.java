package ua.kpi.comsys.vthreads;

import java.util.List;

/**
 * Зовнішній провайдер даних (SkyScanner, Booking, Expedia).
 *
 * <p>Виклик {@link #fetchOffers(SearchQuery)} є блокуючим (імітує мережеве I/O)
 * і може завершитися винятком.
 */
public interface TravelProvider {

    /** Назва провайдера. */
    String name();

    /**
     * Повертає пропозиції провайдера для запиту.
     *
     * @throws RuntimeException у разі збою провайдера
     */
    List<TravelOffer> fetchOffers(SearchQuery query);
}
