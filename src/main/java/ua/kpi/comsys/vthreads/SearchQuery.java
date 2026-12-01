package ua.kpi.comsys.vthreads;

import java.time.LocalDate;

/**
 * Пошуковий запит клієнта: звідки, куди та на яку дату.
 *
 * <p>Запис не валідує себе сам: правило для дати залежить від поточного дня,
 * тому перевірку виконує сервіс через {@link SearchQueryValidator} у момент запиту.
 *
 * @param origin      IATA-код аеропорту вильоту (наприклад, {@code "KBP"})
 * @param destination IATA-код аеропорту прибуття (наприклад, {@code "LHR"})
 * @param date        дата подорожі
 */
public record SearchQuery(
        String origin,
        String destination,
        LocalDate date
) {
}
