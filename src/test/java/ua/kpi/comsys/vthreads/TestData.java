package ua.kpi.comsys.vthreads;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;

/** Спільні тестові дані з фіксованою «поточною» датою. */
final class TestData {

    static final LocalDate TODAY = LocalDate.of(2026, 6, 15);
    static final Clock FIXED_CLOCK = Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    static final SearchQueryValidator VALIDATOR = new SearchQueryValidator(FIXED_CLOCK);
    static final SearchQuery VALID_QUERY = new SearchQuery("KBP", "LHR", TODAY.plusDays(30));

    private TestData() {
    }
}
