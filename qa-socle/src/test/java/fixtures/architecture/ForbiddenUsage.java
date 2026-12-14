package fixtures.architecture;

import com.example.qa.sync.SoftAssertionExtension;
import com.example.qa.page.QaPageObject;
import org.openqa.selenium.By;

/** Hors du périmètre du socle pour tester la détection des violations côté consommateur. */
public class ForbiddenUsage {
    public static class Page extends QaPageObject {
        void bypass() {
            $(By.id("id"));
            find("#id");
            element(By.id("id"));
        }
    }

    public static class ValidPage extends QaPageObject {
        void viaFacade() {
            web.click(By.id("id"));
            java.util.regex.Pattern.compile("id").matcher("id").find();
        }
    }

    static int shared;
    ch.qos.logback.classic.Logger binding;
    SoftAssertionExtension internal;
}
