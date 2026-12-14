package com.example.qa.sync;

import io.appium.java_client.InteractsWithApps;
import io.appium.java_client.PushesFiles;
import io.appium.java_client.remote.SupportsContextSwitching;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.thucydides.core.webdriver.ThucydidesWebDriverSupport;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.HasCapabilities;
import org.openqa.selenium.ImmutableCapabilities;
import org.openqa.selenium.Point;
import org.openqa.selenium.Rectangle;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.interactions.Interactive;
import org.openqa.selenium.interactions.Sequence;

import static org.junit.jupiter.api.Assertions.*;

class MobileSyncTest {
    private static final Rectangle BOX = new Rectangle(10, 20, 90, 120);

    @SuppressWarnings("unchecked")
    private List<Map<String,Object>> actions(Sequence sequence) {
        return (List<Map<String,Object>>) sequence.encode().get("actions");
    }

    @Test
    void glissementEtDoubleTap() {
        var swipe = actions(Touch.swipe(BOX, SwipeDirection.UP));
        assertEquals(95, swipe.get(0).get("y"));
        assertEquals(35, swipe.get(3).get("y"));
        assertEquals("pointerUp", swipe.get(4).get("type"));
        var taps = actions(Touch.tap(new Point(10, 20), Duration.ofMillis(70), true));
        assertEquals(2, taps.stream().filter(a -> "pointerDown".equals(a.get("type"))).count());
    }

    @Test
    void pinchEtZoomInversentLesTrajectoires() {
        var pinch = Touch.scale(BOX, false);
        var zoom = Touch.scale(BOX, true);
        assertEquals(2, pinch.size());
        for (int i = 0; i < 2; i++) {
            assertEquals(actions(pinch.get(i)).get(0).get("x"), actions(zoom.get(i)).get(3).get("x"));
            assertEquals(actions(pinch.get(i)).get(3).get("x"), actions(zoom.get(i)).get(0).get("x"));
        }
    }

    @Test
    void commandesViaDriverSerenitySimule() {
        List<String> calls = new ArrayList<>();
        WebDriver driver = (WebDriver) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{WebDriver.class, Interactive.class, InteractsWithApps.class, PushesFiles.class,
                        SupportsContextSwitching.class, HasCapabilities.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "hashCode": return System.identityHashCode(proxy);
                        case "equals": return proxy == args[0];
                        case "toString": return "Appium simulé";
                        case "getCapabilities": return new ImmutableCapabilities("appium:appPackage", "demo");
                        case "getContextHandles": return Set.of("NATIVE_APP", "WEBVIEW_demo");
                        case "context", "activateApp", "terminateApp":
                            calls.add(method.getName() + ":" + args[0]);
                            return method.getName().equals("context") ? proxy : true;
                        case "perform": calls.add("perform"); break;
                        case "pushFile": calls.add(new String((byte[]) args[1], java.nio.charset.StandardCharsets.UTF_8)); break;
                        default: break;
                    }
                    return null;
                });
        ThucydidesWebDriverSupport.useDriver(driver);
        try {
            MobileSync mobile = new MobileSync();
            mobile.tap(10, 20);
            mobile.switchToWebViewContext();
            mobile.switchToNativeContext();
            mobile.resetApp();
            mobile.pushFile("test", new byte[]{0, 1, 2});
            assertEquals(List.of("perform", "context:WEBVIEW_demo", "context:NATIVE_APP",
                    "terminateApp:demo", "activateApp:demo", "AAEC"), calls);
        } finally {
            ThucydidesWebDriverSupport.closeDriver();
        }
    }
}
