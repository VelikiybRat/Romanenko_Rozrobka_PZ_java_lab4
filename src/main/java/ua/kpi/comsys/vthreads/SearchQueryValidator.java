package ua.kpi.comsys.vthreads;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Сувора валідація {@link SearchQuery} згідно з матрицею допустимих значень.
 *
 * <ul>
 *     <li>{@code origin}, {@code destination}: IATA-код із трьох латинських літер у верхньому регістрі;</li>
 *     <li>{@code destination} не дорівнює {@code origin};</li>
 *     <li>{@code date}: від {@code LocalDate.now()} до {@code LocalDate.now().plusYears(1)} включно.</li>
 * </ul>
 *
 * <p>Поточна дата береться з {@link Clock}, тому валідатор детерміновано тестується.
 */
public final class SearchQueryValidator {

    private static final Pattern IATA_CODE = Pattern.compile("[A-Z]{3}");

    private final Clock clock;

    public SearchQueryValidator() {
        this(Clock.systemDefaultZone());
    }

    public SearchQueryValidator(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * @throws IllegalArgumentException якщо запит або будь-яке поле некоректні
     */
    public void validate(SearchQuery query) {
        if (query == null) {
            throw new IllegalArgumentException("SearchQuery cannot be null");
        }
        requireIataCode(query.origin(), "origin");
        requireIataCode(query.destination(), "destination");
        if (query.origin().equals(query.destination())) {
            throw new IllegalArgumentException(
                    "destination must not be equal to origin: " + query.origin());
        }
        requireDateInRange(query.date());
    }

    private static void requireIataCode(String code, String field) {
        if (code == null) {
            throw new IllegalArgumentException(field + " cannot be null");
        }
        if (!IATA_CODE.matcher(code).matches()) {
            throw new IllegalArgumentException(
                    field + " must be a 3-letter uppercase IATA code, but was: '" + code + "'");
        }
    }

    private void requireDateInRange(LocalDate date) {
        if (date == null) {
            throw new IllegalArgumentException("date cannot be null");
        }
        LocalDate today = LocalDate.now(clock);
        LocalDate latest = today.plusYears(1);
        if (date.isBefore(today) || date.isAfter(latest)) {
            throw new IllegalArgumentException(
                    "date must be between " + today + " and " + latest + ", but was: " + date);
        }
    }
}
