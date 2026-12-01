package ua.kpi.comsys.vthreads;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.kpi.comsys.vthreads.TestData.TODAY;
import static ua.kpi.comsys.vthreads.TestData.VALIDATOR;

import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SearchQueryValidatorTest {

    private static void assertInvalid(SearchQuery query, String expectedMessagePart) {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> VALIDATOR.validate(query));
        assertTrue(ex.getMessage().contains(expectedMessagePart),
                () -> "message '" + ex.getMessage() + "' should contain '" + expectedMessagePart + "'");
    }

    @Test
    @DisplayName("коректний запит проходить валідацію")
    void validQueryPasses() {
        assertDoesNotThrow(() -> VALIDATOR.validate(new SearchQuery("KBP", "LHR", TODAY.plusDays(10))));
    }

    @ParameterizedTest(name = "приймає IATA-код {0}")
    @ValueSource(strings = {"KBP", "LHR", "JFK", "CDG", "FRA"})
    void acceptsIataCodesFromTask(String code) {
        String other = code.equals("KBP") ? "LHR" : "KBP";
        assertDoesNotThrow(() -> VALIDATOR.validate(new SearchQuery(code, other, TODAY.plusDays(1))));
    }

    @Test
    @DisplayName("null-запит -> IllegalArgumentException")
    void nullQuery() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> VALIDATOR.validate(null));
        assertEquals("SearchQuery cannot be null", ex.getMessage());
    }

    @Test
    @DisplayName("null-поля -> IllegalArgumentException з назвою поля")
    void nullFields() {
        assertInvalid(new SearchQuery(null, "LHR", TODAY), "origin");
        assertInvalid(new SearchQuery("KBP", null, TODAY), "destination");
        assertInvalid(new SearchQuery("KBP", "LHR", null), "date");
    }

    @ParameterizedTest(name = "некоректний origin ''{0}''")
    @ValueSource(strings = {"", "KB", "KBPX", "kbp", "Kbp", "K1P", "KB ", " KBP", "КВР", "123"})
    void invalidOrigin(String origin) {
        assertInvalid(new SearchQuery(origin, "LHR", TODAY.plusDays(1)), "origin");
    }

    @ParameterizedTest(name = "некоректний destination ''{0}''")
    @ValueSource(strings = {"", "LH", "LHRX", "lhr", "L-R", "LHR\n"})
    void invalidDestination(String destination) {
        assertInvalid(new SearchQuery("KBP", destination, TODAY.plusDays(1)), "destination");
    }

    @Test
    @DisplayName("destination не може дорівнювати origin")
    void sameOriginAndDestination() {
        assertInvalid(new SearchQuery("KBP", "KBP", TODAY.plusDays(1)), "must not be equal to origin");
    }

    @Test
    @DisplayName("дата в минулому -> IllegalArgumentException")
    void pastDate() {
        assertInvalid(new SearchQuery("KBP", "LHR", TODAY.minusDays(1)), "date");
    }

    @Test
    @DisplayName("межі діапазону дат: сьогодні та рівно через рік приймаються")
    void dateBoundsAreInclusive() {
        assertDoesNotThrow(() -> VALIDATOR.validate(new SearchQuery("KBP", "LHR", TODAY)));
        assertDoesNotThrow(() -> VALIDATOR.validate(new SearchQuery("KBP", "LHR", TODAY.plusYears(1))));
    }

    @Test
    @DisplayName("дата пізніше ніж через рік -> IllegalArgumentException")
    void dateTooFar() {
        assertInvalid(new SearchQuery("KBP", "LHR", TODAY.plusYears(1).plusDays(1)), "date");
    }

    @Test
    @DisplayName("валідатор за замовчуванням використовує системний годинник")
    void defaultValidatorUsesSystemClock() {
        SearchQueryValidator validator = new SearchQueryValidator();
        assertDoesNotThrow(() -> validator.validate(new SearchQuery("KBP", "LHR", LocalDate.now().plusDays(1))));
        assertThrows(IllegalArgumentException.class,
                () -> validator.validate(new SearchQuery("KBP", "LHR", LocalDate.now().minusDays(1))));
    }
}
