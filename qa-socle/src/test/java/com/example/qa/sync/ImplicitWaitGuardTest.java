package com.example.qa.sync;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import net.thucydides.core.webdriver.ThucydidesWebDriverSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

import static org.junit.jupiter.api.Assertions.*;

class ImplicitWaitGuardTest {
    private final AtomicInteger calls = new AtomicInteger();
    private final IllegalStateException failure = new IllegalStateException("opération interrompue");

    @BeforeEach
    void installDriver() {
        var driver = (WebDriver) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{WebDriver.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "pilote sans ConfigurableTimeouts";
                    case "findElements" -> {
                        calls.incrementAndGet();
                        throw failure;
                    }
                    default -> null;
                });
        ThucydidesWebDriverSupport.useDriver(driver);
    }

    @AfterEach
    void closeDriver() {
        ThucydidesWebDriverSupport.closeDriver();
    }

    @Test
    void uneExceptionDuPiloteNeRelancePasOperation() {
        var web = new WebSync();
        assertSame(failure, assertThrows(IllegalStateException.class, () -> web.count(By.id("test"))));
        assertEquals(1, calls.get());
    }

    @Test
    void plafondInvalideRefuseAvantTouteOperationEtNonMemorise() {
        String key = AbstractSyncManager.PAGE_LOAD_TIMEOUT_KEY;
        String previous = System.setProperty(key, "invalide");
        try {
            var web = new WebSync();
            for (int i = 0; i < 2; i++) {
                assertThrows(SyncException.class, () -> web.count(By.id("test")));
            }
            assertEquals(0, calls.get());
        } finally {
            if (previous == null) System.clearProperty(key);
            else System.setProperty(key, previous);
        }
    }
}
