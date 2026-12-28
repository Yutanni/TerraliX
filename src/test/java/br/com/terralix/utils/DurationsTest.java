package br.com.terralix.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DurationsTest {

    @Test
    void escreveAsDuasMaioresUnidades() {
        assertEquals("0 s", Durations.text(Duration.ZERO));
        assertEquals("1 s", Durations.text(Duration.ofMillis(10)));
        assertEquals("1 min 30 s", Durations.text(Duration.ofSeconds(90)));
        assertEquals("2 d", Durations.text(Duration.ofDays(2).plusMinutes(5)));
        assertEquals("1 d 3 h", Durations.text(Duration.ofHours(27).plusMinutes(5)));
    }

    @Test
    void leOFormatoDosFiltros() {
        assertEquals(Optional.of(Duration.ofDays(1).plusHours(12)), Durations.parse("1d12h"));
        assertEquals(Optional.of(Duration.ofMinutes(30)), Durations.parse("30M"));
        for (String wrong : List.of("", "d", "10", "3x", "1d-2h", "1d 2h")) {
            assertEquals(Optional.empty(), Durations.parse(wrong), wrong);
        }
    }
}
