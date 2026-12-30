package br.com.terralix.storage;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SqliteDriverTest {

    @Test
    void soOsServidoresAntigosPrecisamDeOutroDriver() {
        assertFalse(SqliteDriver.isRecent("3.7.2"));
        assertFalse(SqliteDriver.isRecent("3.34.0"));
        assertTrue(SqliteDriver.isRecent("3.35.5"));
        assertTrue(SqliteDriver.isRecent("3.49.1"));
        assertTrue(SqliteDriver.isRecent("4.0.0"));
    }
}
