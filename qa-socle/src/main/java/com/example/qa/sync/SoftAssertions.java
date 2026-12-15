package com.example.qa.sync;

import java.util.ArrayList;
import java.util.List;

import net.serenitybdd.model.environment.EnvironmentSpecificConfiguration;
import net.thucydides.core.steps.StepEventBus;
import net.thucydides.model.environment.SystemEnvironmentVariables;
import net.thucydides.model.steps.ExecutedStepDescription;
import net.thucydides.model.steps.StepFailure;
import net.thucydides.model.util.EnvironmentVariables;

/**
 * Collecteur d'assertions <b>souples</b> (soft-assert) du socle, par thread de test.
 *
 * <p><b>Deux modes</b>, pilotés par la clé Serenity {@link #SOFT_KEY} (défaut {@link #SOFT_DEFAULT} =
 * <i>hard</i>) :
 * <ul>
 *   <li><b>hard</b> (défaut) : toute {@link AssertionError} est relancée <b>immédiatement</b>
 *       (fail-fast, comportement JUnit habituel) ;</li>
 *   <li><b>soft</b> ({@code qa.assertions.soft=true}) : l'échec est <b>accumulé</b> et l'exécution
 *       <b>continue</b> ; l'agrégat est levé en <b>fin de test</b> par {@link SoftAssertionExtension}.</li>
 * </ul>
 *
 * <p><b>Pourquoi une extension, pas le listener</b> (D22-bis / piège C1) : un
 * {@code TestExecutionListener} (comme {@code TestFailureManager}) <b>observe</b> l'échec mais tourne
 * <b>après</b> le scellé du verdict — il ne peut pas transformer un test vert en rouge. Seule une
 * extension Jupiter ({@code AfterTestExecutionCallback}) « vote » l'échec au bon moment. Ce collecteur
 * ne fait qu'<b>accumuler</b> ; c'est {@link SoftAssertionExtension} qui <b>draine et fait échouer</b>.
 *
 * <p>Package-private (D15) : appelé par les {@code should…} du domaine sync, jamais par le
 * consommateur. État confiné au thread ({@link ThreadLocal}), purgé en fin de test → sûr en parallèle.
 */
final class SoftAssertions {

	/** Clé activant le mode souple (défaut {@link #SOFT_DEFAULT}). Lue via la config Serenity (D19). */
	public static final String SOFT_KEY = "qa.assertions.soft";

	/** Mode par défaut : {@code false} = hard (fail-fast). */
	public static final boolean SOFT_DEFAULT = false;

	/** Échecs souples accumulés pour le thread de test courant. Purgé par {@link #assertAllAndClear()}. */
	// Sans callback de fin sur ce thread, l'échec doit remonter immédiatement.
	private static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();

	static void beginTest() {
		ACTIVE.set(true);
	}

	static void endTest() {
		ACTIVE.remove();
		COLLECTED.remove();
	}

	private static final ThreadLocal<List<AssertionError>> COLLECTED = ThreadLocal.withInitial(ArrayList::new);

	private SoftAssertions() {
	}

	static void collect(AssertionError failure) {
		COLLECTED.get().add(failure);
	}

	/**
	 * Terminer la vérification déjà ouverte par AtomicStep. Le mode soft de Serenity
	 * permet une capture par échec. Conserver un éventuel échec dur antérieur et
	 * autoriser la suite du parcours après un échec souple (PA-15).
	 */
	static void report(StepEventBus bus, ExecutedStepDescription step, AssertionError failure) {
		boolean softBefore = bus.softAssertsActive();
		boolean failedBefore = bus.aStepInTheCurrentTestHasFailed();
		bus.enableSoftAsserts();
		try {
			bus.stepFailed(new StepFailure(step, failure));
		} catch (RuntimeException reportingIssue) {
			failure.addSuppressed(reportingIssue);
		} finally {
			if (!softBefore) {
				bus.disableSoftAsserts();
			}
			if (!failedBefore) {
				bus.clearStepFailures();
			}
		}
	}

	/**
	 * Draine les échecs souples du thread courant <b>et purge</b> le collecteur. S'il en reste au moins
	 * un, lève un agrégat (le test échoue), chaque échec d'origine joint en {@code suppressed}. Hors mode
	 * soft, la liste est toujours vide → no-op. Appelé par {@link SoftAssertionExtension} en fin de test.
	 */
	static void assertAllAndClear() {
		List<AssertionError> failures = COLLECTED.get();
		COLLECTED.remove();
		if (failures.isEmpty()) {
			return;
		}
		AssertionError aggregate = new AssertionError(buildMessage(failures));
		failures.forEach(aggregate::addSuppressed);
		throw aggregate;
	}

	private static String buildMessage(List<AssertionError> failures) {
		StringBuilder sb = new StringBuilder(failures.size() + " assertion(s) souple(s) en échec :");
		int index = 1;
		for (AssertionError failure : failures) {
			sb.append("\n  ").append(index++).append(". ").append(failure.getMessage());
		}
		return sb.toString();
	}

	static boolean collecting() {
		if (!Boolean.TRUE.equals(ACTIVE.get())) {
			return false;
		}
		EnvironmentVariables env = SystemEnvironmentVariables.createEnvironmentVariables();
		return EnvironmentSpecificConfiguration.from(env).getOptionalProperty(SOFT_KEY)
				.map(Boolean::parseBoolean).orElse(SOFT_DEFAULT);
	}
}
