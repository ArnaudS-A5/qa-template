package com.example.qa.sync;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

import io.appium.java_client.*;
import io.appium.java_client.android.nativekey.*;
import io.appium.java_client.remote.SupportsContextSwitching;
import io.appium.java_client.remote.SupportsRotation;
import net.thucydides.core.webdriver.WebDriverFacade;
import org.openqa.selenium.*;
import org.openqa.selenium.interactions.Interactive;
import org.openqa.selenium.interactions.Sequence;

/**
 * Façade de synchronisation et d'interaction <b>mobile</b> (Appium).
 *
 * <p>Hérite d'{@code AbstractSyncManager} (moteur commun, package-private) <b>tout</b> le socle commun (moteur {@code fluentWait} +
 * flag JS, et l'intégralité des actions/lectures/états/attentes par {@link By}). C'est possible sans
 * duplication car {@code AppiumDriver} est un {@code WebDriver} et {@code AppiumBy} (accessibilityId,
 * iOSClassChain, androidUIAutomator...) est un {@code By} : la résolution d'élément via
 * {@code WebElementFacade} fonctionne donc à l'identique. {@code MobileSync} n'ajoute que les
 * <b>gestes spécifiques mobile</b> que ni Selenium ni Serenity ne couvrent.
 *
 * <p><b>Driver</b> (D19) : les gestes s'appuient sur le {@code WebDriver} Serenity du thread courant,
 * casté en interne en {@code AppiumDriver} ({@code AndroidDriver}/{@code IOSDriver}) — <b>aucun type
 * Appium n'apparaît dans ce contrat public</b> (mêmes principes de neutralité que D12/D15). Les gestes
 * passent par les Actions W3C / les commandes {@code mobile:} du java-client (présent au classpath,
 * transitif de {@code serenity-core}).
 *
 * <p><b>No-leak (D3)</b> conservé : tout passe par {@code By}. La recherche imbriquée {@link #within(By)}
 * renvoie un {@code MobileSync} (retour covariant).
 *
 * <p><b>Non extensible</b> (D15) : cette façade est {@code final}. Le socle est livré recetté par
 * {@code qa-test} ; un défaut se corrige <b>dans le socle</b>, jamais par une surcharge côté projet.
 *
 * <p>Les gestes tactiles ciblent le contexte natif. Voir docs/mobile.md pour les limites par plateforme.
 */
public final class MobileSync extends AbstractSyncManager {
	private static final Duration TAP = Duration.ofMillis(60);
	private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("qa.mobile");

	private <T> T device(Class<T> type) {
		WebDriver driver = currentDriver();
		if (driver instanceof WebDriverFacade facade) {
			driver = facade.getProxiedDriver();
		}
		if (!type.isInstance(driver)) {
			throw new SyncException("Fonction mobile indisponible : " + type.getSimpleName());
		}
		return type.cast(driver);
	}

	private <T> T run(String name, Supplier<T> action) {
		LOG.info("Mobile : {}", name);
		try {
			return action.get();
		} catch (WebDriverException | IllegalArgumentException error) {
			// Les erreurs de transport peuvent inclure le contenu des fichiers.
			throw new SyncException("Échec mobile " + name + " (" + error.getClass().getSimpleName() + ")");
		}
	}

	private void command(String name, Runnable action) {
		run(name, () -> {
			action.run();
			return null;
		});
	}

	private void gesture(String name, Sequence sequence) {
		command(name, () -> device(Interactive.class).perform(List.of(sequence)));
	}

	private String appId() {
		Capabilities caps = device(HasCapabilities.class).getCapabilities();
		for (String key : List.of("appium:appPackage", "appium:bundleId", "appPackage", "bundleId")) {
			if (caps.getCapability(key) instanceof String id && !id.isBlank()) {
				return id;
			}
		}
		throw new SyncException("Capacité appium:appPackage ou appium:bundleId requise.");
	}

	/** Façade mobile au profil de timeout par défaut ({@link SyncTimeout#MEDIUM}). */
	public MobileSync() {
		super(SyncTimeout.MEDIUM);
	}

	/** Façade mobile au profil de timeout donné (zone plus ou moins lente à se charger). */
	public MobileSync(SyncTimeout timeout) {
		super(timeout);
	}

	/** Vue bornée {@code within} (usage interne, cf. {@link #within(By)}). */
	MobileSync(AbstractSyncManager parent, By container) {
		super(parent, container);
	}

	@Override
	public MobileSync within(By container) {
		return new MobileSync(this, container);
	}

	// ============================================================================================
	// Gestes tactiles (W3C Actions / mobile: commands)
	// ============================================================================================

	/** Tape une fois sur l'élément cible. */
	public void tap(By locator) {
		AtomicStep.run("Appuyer", locator, () -> tapAt(Touch.center(getRect(locator))));
	}

	/** Tape une fois aux coordonnées écran données. */
	public void tap(int x, int y) {
		AtomicStep.run("Appuyer", null, () -> tapAt(new Point(x, y)));
	}

	private void tapAt(Point point) {
		gesture("tap", Touch.tap(point, TAP, false));
	}

	/** Double-tape sur l'élément cible. */
	public void doubleTap(By locator) {
		AtomicStep.run("Appuyer deux fois", locator,
				() -> gesture("doubleTap", Touch.tap(Touch.center(getRect(locator)), TAP, true)));
	}

	/** Appui long sur l'élément cible pendant la durée donnée. */
	public void longPress(By locator, Duration duration) {
		AtomicStep.run("Effectuer un appui long", locator,
				() -> gesture("longPress", Touch.tap(Touch.center(getRect(locator)), duration, false)));
	}

	/** Glisse d'un point à un autre (coordonnées écran). */
	public void swipe(int startX, int startY, int endX, int endY, Duration duration) {
		AtomicStep.run("Balayer", null, () -> {
			gesture("swipe", Touch.move("swipe", new Point(startX, startY), new Point(endX, endY),
					Duration.ZERO, duration));
		});
	}

	/** Balaye l'élément cible dans une direction (haut/bas/gauche/droite). */
	public void swipe(By locator, SwipeDirection direction) {
		AtomicStep.run("Balayer", locator, () -> gesture("swipe", Touch.swipe(getRect(locator), direction)));
	}

	/** Fait défiler jusqu'à rendre l'élément cible visible. */
	public void scrollTo(By locator) {
		AtomicStep.run("Faire défiler jusqu’à la cible", locator, () -> {
			for (int i = 0; i <= 10; i++) {
				if (count(locator) > 0 && isCurrentlyVisible(locator)) {
					return;
				}
				if (i < 10) {
					Dimension size = currentDriver().manage().window().getSize();
					gesture("scrollTo", Touch.swipe(new Rectangle(new Point(0, 0), size), SwipeDirection.UP));
				}
			}
			throw new SyncException("Élément invisible après 10 balayages : " + locator);
		});
	}

	/** Fait défiler le conteneur cible dans une direction. */
	public void scroll(By container, SwipeDirection direction) {
		AtomicStep.run("Faire défiler", container, () -> swipe(container, direction));
	}

	/** Pince (zoom arrière) sur l'élément cible. */
	public void pinch(By locator) {
		AtomicStep.run("Réduire", locator,
				() -> command("pinch", () -> device(Interactive.class).perform(Touch.scale(getRect(locator), false))));
	}

	/** Écarte (zoom avant) sur l'élément cible. */
	public void zoom(By locator) {
		AtomicStep.run("Agrandir", locator,
				() -> command("zoom", () -> device(Interactive.class).perform(Touch.scale(getRect(locator), true))));
	}

	/** Glisser-déposer d'un élément source vers un élément cible. */
	public void dragAndDrop(By source, By target) {
		AtomicStep.run("Glisser et déposer", source, () -> {
			gesture("dragAndDrop", Touch.move("drag", Touch.center(getRect(source)), Touch.center(getRect(target)),
					Duration.ofMillis(600), Duration.ofMillis(550)));
		});
	}

	// ============================================================================================
	// Clavier / matériel
	// ============================================================================================

	/** Masque le clavier virtuel s'il est affiché. */
	public void hideKeyboard() {
		AtomicStep.run("Masquer le clavier", null, () -> {
			if (isKeyboardShown()) {
				command("hideKeyboard", () -> device(HidesKeyboard.class).hideKeyboard());
			}
		});
	}

	/** Le clavier virtuel est-il actuellement affiché. */
	public boolean isKeyboardShown() {
		return AtomicStep.call("Vérifier la visibilité du clavier", null,
				() -> run("isKeyboardShown", () -> device(HasOnScreenKeyboard.class).isKeyboardShown()));
	}

	/** Presse une touche matérielle/système (back, home, volume...) identifiée par {@code keyName}. */
	public void pressKey(String keyName) {
		AtomicStep.run("Appuyer sur une touche", null, () -> {
			command("pressKey", () -> {
				if ("ios".equalsIgnoreCase(String.valueOf(device(HasCapabilities.class)
						.getCapabilities().getCapability("platformName")))) {
					device(JavascriptExecutor.class).executeScript("mobile: pressButton", Map.of("name", keyName));
				} else {
					device(PressesKey.class).pressKey(new KeyEvent(AndroidKey.valueOf(keyName.toUpperCase(Locale.ROOT))));
				}
			});
		});
	}

	// ============================================================================================
	// Orientation / contexte (natif ⇄ webview)
	// ============================================================================================

	/** Passe l'appareil en mode portrait. */
	public void rotatePortrait() {
		AtomicStep.run("Passer en mode portrait", null,
				() -> command("portrait", () -> device(SupportsRotation.class).rotate(ScreenOrientation.PORTRAIT)));
	}

	/** Passe l'appareil en mode paysage. */
	public void rotateLandscape() {
		AtomicStep.run("Passer en mode paysage", null,
				() -> command("landscape", () -> device(SupportsRotation.class).rotate(ScreenOrientation.LANDSCAPE)));
	}

	/** Orientation courante de l'appareil (ex. {@code "PORTRAIT"} / {@code "LANDSCAPE"}). */
	public String getOrientation() {
		return AtomicStep.call("Lire l’orientation", null,
				() -> run("orientation", () -> device(SupportsRotation.class).getOrientation().name()));
	}

	/** Bascule vers le contexte natif de l'application. */
	public void switchToNativeContext() {
		AtomicStep.run("Activer le contexte natif", null,
				() -> command("native", () -> device(SupportsContextSwitching.class).context("NATIVE_APP")));
	}

	/** Bascule vers le premier contexte WebView disponible. */
	public void switchToWebViewContext() {
		AtomicStep.run("Activer la vue web", null, () -> {
			command("webview", () -> {
				var contexts = device(SupportsContextSwitching.class);
				contexts.context(contexts.getContextHandles().stream().filter(c -> c.startsWith("WEBVIEW"))
						.findFirst().orElseThrow(() -> new SyncException("Aucune WebView disponible.")));
			});
		});
	}

	/** Nom du contexte courant (ex. {@code "NATIVE_APP"} / {@code "WEBVIEW_..."}). */
	public String getCurrentContext() {
		return AtomicStep.call("Lire le contexte", null,
				() -> run("context", () -> device(SupportsContextSwitching.class).getContext()));
	}

	// ============================================================================================
	// Cycle de vie application / fichiers
	// ============================================================================================

	/** Met l'application au premier plan (lancement / réveil). */
	public void launchApp() {
		AtomicStep.run("Lancer l’application", null,
				() -> command("launchApp", () -> device(InteractsWithApps.class).activateApp(appId())));
	}

	/** Met l'application en arrière-plan pour la durée donnée. */
	public void runAppInBackground(Duration duration) {
		AtomicStep.run("Mettre en arrière-plan", null,
				() -> command("background", () -> device(InteractsWithApps.class).runAppInBackground(duration)));
	}

	/** Redémarre le processus de l’application sans effacer ses données. */
	public void resetApp() {
		AtomicStep.run("Redémarrer l’application", null, () -> {
			command("resetApp", () -> {
				String id = appId();
				var apps = device(InteractsWithApps.class);
				apps.terminateApp(id);
				apps.activateApp(id);
			});
		});
	}

	/** Envoie un fichier sur l'appareil au chemin distant donné. */
	public void pushFile(String remotePath, byte[] data) {
		AtomicStep.run("Envoyer un fichier", null,
				() -> command("pushFile", () -> device(PushesFiles.class).pushFile(remotePath, Base64.getEncoder().encode(data))));
	}

	/** Récupère un fichier de l'appareil au chemin distant donné. */
	public byte[] pullFile(String remotePath) {
		return AtomicStep.call("Récupérer un fichier", null,
				() -> run("pullFile", () -> device(PullsFiles.class).pullFile(remotePath)));
	}
}
