package com.example.qa.log;

import java.net.URL;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.classic.spi.Configurator;
import ch.qos.logback.core.joran.spi.JoranException;
import ch.qos.logback.core.spi.ContextAwareBase;

/**
 * Configuration interne du log live (D16-bis), découverte via ServiceLoader.
 * Seul le niveau du logger « qa » est réglable via qa.logger.level (WARN par défaut).
 * Les artefacts KO restent à la charge de TestFailureManager.
 */
public final class LogbackConfigurator extends ContextAwareBase implements Configurator {

	@Override
	public ExecutionStatus configure(LoggerContext context) {
		return configure(context, LogbackConfigurator.class.getClassLoader());
	}

	ExecutionStatus configure(LoggerContext context, ClassLoader loader) {
		// Logback consulte les services AVANT son résolveur XML. Lui laisser choisir
		// le fichier local pour conserver son ordre de priorité et ses diagnostics.
		if (System.getProperty("logback.configurationFile") != null
				|| loader.getResource("logback-test.xml") != null
				|| loader.getResource("logback.xml") != null) {
			return ExecutionStatus.INVOKE_NEXT_IF_ANY;
		}
		URL resource = loader.getResource("logback-socle.xml");
		if (resource == null) {
			return ExecutionStatus.INVOKE_NEXT_IF_ANY;
		}
		JoranConfigurator xml = new JoranConfigurator();
		xml.setContext(context);
		try {
			xml.doConfigure(resource);
			return ExecutionStatus.DO_NOT_INVOKE_NEXT_IF_ANY;
		} catch (JoranException e) {
			context.getStatusManager().add(new ch.qos.logback.core.status.ErrorStatus(
					"Configuration Logback du socle illisible", this, e));
			return ExecutionStatus.INVOKE_NEXT_IF_ANY;
		}
	}
}
