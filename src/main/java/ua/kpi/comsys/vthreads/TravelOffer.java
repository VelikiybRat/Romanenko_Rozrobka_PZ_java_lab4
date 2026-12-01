package ua.kpi.comsys.vthreads;

import java.math.BigDecimal;

/**
 * Пропозиція (переліт + готель) від одного провайдера.
 *
 * @param providerName назва провайдера, що сформував пропозицію
 * @param price        ціна в USD, діапазон [50.00, 2500.00]
 * @param rating       рейтинг, діапазон [1.0, 5.0]
 * @param details      текстовий опис пропозиції
 */
public record TravelOffer(
        String providerName,
        BigDecimal price,
        double rating,
        String details
) {
}
