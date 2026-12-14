package com.example.qa.log;

import java.net.URL;
import java.util.ServiceLoader;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.Configurator;

import static ch.qos.logback.classic.spi.Configurator.ExecutionStatus.DO_NOT_INVOKE_NEXT_IF_ANY;
import static ch.qos.logback.classic.spi.Configurator.ExecutionStatus.INVOKE_NEXT_IF_ANY;
import static org.junit.jupiter.api.Assertions.*;

class LogbackConfiguratorTest {
	private final LoggerContext context = new LoggerContext();

	@AfterEach
	void stop() {
		context.stop();
	}

	@Test
	void serviceProvidesQuietConsoleByDefault() {
		Configurator service = ServiceLoader.load(Configurator.class).stream()
				.filter(provider -> provider.type() == LogbackConfigurator.class)
				.findFirst().orElseThrow().get();
		assertEquals(DO_NOT_INVOKE_NEXT_IF_ANY, service.configure(context));
		assertEquals(Level.WARN, context.getLogger("qa").getLevel());
		assertTrue(context.getLogger("ROOT").getAppender("QA_CONSOLE").isStarted());
	}

	@Test
	void levelOnlyAffectsQaNamespace() {
		context.putProperty("qa.logger.level", "DEBUG");
		assertEquals(DO_NOT_INVOKE_NEXT_IF_ANY, new LogbackConfigurator().configure(context));
		assertEquals(Level.DEBUG, context.getLogger("qa").getLevel());
		assertEquals(Level.WARN, context.getLogger("ROOT").getLevel());
	}

	@ParameterizedTest
	@ValueSource(strings = {"logback.xml", "logback-test.xml"})
	void consumerXmlTakesPrecedence(String localFile) {
		ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
			@Override
			public URL getResource(String name) {
				return super.getResource(name.equals(localFile) ? "logback-socle.xml" : name);
			}
		};
		assertEquals(INVOKE_NEXT_IF_ANY, new LogbackConfigurator().configure(context, loader));
		assertNull(context.getLogger("ROOT").getAppender("QA_CONSOLE"));
	}
}
