package com.example.qa.secret;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SecretHierarchyTest {
    @Test
    void facadeStable() {
        assertInstanceOf(CyberArkApiClient.class, SecretManagers.get());
        assertSame(SecretManagers.get(), SecretManagers.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{bad-leak", "null", "{}", "{\"Content\":false}", "{\"Content\":\"\"}"})
    void reponseInvalideSansFuite(String body) {
        SecretException failure = assertThrows(SecretException.class, () -> CyberArkApiClient.extract(body));
        assertNull(failure.getCause());
        assertFalse(failure.getMessage().contains("bad-leak"));
    }

    @Test
    void conserveLesEspacesDuSecret() {
        assertEquals(" test ", CyberArkApiClient.extract("{\"Content\":\" test \"}").value());
    }
}
