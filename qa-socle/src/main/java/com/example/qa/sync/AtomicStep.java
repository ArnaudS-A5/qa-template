package com.example.qa.sync;

import java.util.function.Supplier;

import net.thucydides.core.steps.StepEventBus;
import net.thucydides.model.steps.ExecutedStepDescription;
import net.thucydides.model.steps.StepFailure;
import org.openqa.selenium.By;

/**
 * Une interaction sous l'étape métier en cours. Seule la commande externe est
 * publiée, même si sa réalisation enchaîne plusieurs sondages ou gestes.
 * Les valeurs saisies, lues et les objets Secret ne participent jamais au titre.
 */
final class AtomicStep {
	private static final ThreadLocal<Boolean> RUNNING = new ThreadLocal<>();

	private AtomicStep() {}

	static void run(String label, By target, Runnable action) {
		call(label, target, () -> {
			action.run();
			return null;
		});
	}

	static void check(String label, By target, Runnable assertion) {
		execute(label, target, () -> {
			assertion.run();
			return null;
		}, SoftAssertions.collecting());
	}

	static <T> T call(String label, By target, Supplier<T> action) {
		return execute(label, target, action, false);
	}

	private static <T> T execute(String label, By target, Supplier<T> action, boolean soft) {
		if (RUNNING.get() != null) {
			return action.get();
		}
		StepEventBus bus = StepEventBus.getParallelEventBus();
		if (!bus.areStepsRunning()) {
			try {
				return action.get();
			} catch (AssertionError failure) {
				if (!soft) {
					throw failure;
				}
				SoftAssertions.collect(failure);
				return null;
			}
		}
		String title = target == null ? label : label + " — " + target;
		ExecutedStepDescription step = ExecutedStepDescription.withTitle(title);
		RUNNING.set(true);
		try {
			bus.stepStarted(step);
			T result;
			try {
				result = action.get();
			} catch (RuntimeException | Error failure) {
				if (soft && failure instanceof AssertionError assertion) {
					SoftAssertions.collect(assertion);
					SoftAssertions.report(bus, step, assertion);
					return null;
				}
				try {
					bus.stepFailed(new StepFailure(step, failure));
				} catch (RuntimeException reportingIssue) {
					failure.addSuppressed(reportingIssue);
				}
				throw failure;
			}
			bus.stepFinished();
			return result;
		} finally {
			RUNNING.remove();
		}
	}
}
