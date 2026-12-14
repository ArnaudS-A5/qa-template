package com.example.qa.reporting;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Stream;

import net.serenitybdd.annotations.WithTag;
import net.serenitybdd.annotations.WithTags;
import net.serenitybdd.model.environment.EnvironmentSpecificConfiguration;
import net.thucydides.model.environment.SystemEnvironmentVariables;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Service JUnit interne. Un seul adaptateur actif, sans session partagée entre les tests. */
public final class ReportingListener implements TestExecutionListener {
    private static final Logger LOG = LoggerFactory.getLogger("qa");
    private final Optional<ReportingManager> manager;
    private final Function<MethodSource, Optional<String>> mapping;
    private final ConcurrentMap<String, String> started = new ConcurrentHashMap<>();

    public ReportingListener() {
        this(discover(Thread.currentThread().getContextClassLoader(), ReportingListener::enabled));
    }

    ReportingListener(Optional<ReportingManager> manager) {
        this(manager, manager.isPresent() ? configuredMapping() : source -> Optional.empty());
    }

    ReportingListener(Optional<ReportingManager> manager, Function<MethodSource, Optional<String>> mapping) {
        this.manager = manager;
        this.mapping = mapping;
    }

    private static Function<MethodSource, Optional<String>> configuredMapping() {
        try {
            var env = SystemEnvironmentVariables.createEnvironmentVariables();
            var path = EnvironmentSpecificConfiguration.from(env).getOptionalProperty("qa.reporting.mappingFile");
            if (path.isPresent()) {
                return ReportingMapping.fromFile(Path.of(path.get()));
            }
            return source -> reference(source.getJavaMethod());
        } catch (RuntimeException error) {
            LOG.warn("Reporting désactivé : configuration de mapping invalide.");
            return source -> Optional.empty();
        }
    }

    private static boolean enabled() {
        var env = SystemEnvironmentVariables.createEnvironmentVariables();
        return EnvironmentSpecificConfiguration.from(env)
                .getOptionalProperty("qa.reporting.enabled").map(Boolean::parseBoolean).orElse(true);
    }

    static Optional<ReportingManager> discover(ClassLoader loader, BooleanSupplier enabled) {
        try {
            var providers = ServiceLoader.load(ReportingManager.class, loader).stream().limit(2).toList();
            if (providers.isEmpty()) {
                return Optional.empty();
            }
            if (providers.size() > 1) {
                LOG.warn("Reporting désactivé : plusieurs adaptateurs installés.");
                return Optional.empty();
            }
            return enabled.getAsBoolean() ? Optional.of(providers.get(0).get()) : Optional.empty();
        } catch (RuntimeException | ServiceConfigurationError e) {
            LOG.warn("Reporting désactivé : initialisation impossible ({})", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    @Override
    public void executionStarted(TestIdentifier test) {
        if (manager.isEmpty() || !test.isTest()) {
            return;
        }
        try {
            test.getSource().filter(MethodSource.class::isInstance).map(MethodSource.class::cast)
                    .flatMap(mapping)
                    .ifPresent(id -> {
                        started.put(test.getUniqueId(), id);
                        manager.orElseThrow().publishStart(id);
                    });
        } catch (RuntimeException e) {
            warn(e);
        }
    }

    private static Optional<String> reference(Method method) {
        return Stream.of(method, method.getDeclaringClass()).flatMap(ReportingListener::tags)
                .map(ReportingListener::identifier).filter(id -> !id.isBlank()).findFirst();
    }

    private static Stream<WithTag> tags(AnnotatedElement element) {
        WithTags group = element.getAnnotation(WithTags.class);
        return Stream.concat(Stream.ofNullable(element.getAnnotation(WithTag.class)),
                group == null ? Stream.empty() : Arrays.stream(group.value()));
    }

    private static String identifier(WithTag tag) {
        String[] parts = tag.value().split(":", 2);
        String type = parts.length == 2 ? parts[0] : tag.type();
        if (!"testId".equals(type) && !"alm.testId".equals(type)) {
            return "";
        }
        return (parts.length == 2 ? parts[1] : tag.name()).trim();
    }

    @Override
    public void executionFinished(TestIdentifier test, TestExecutionResult result) {
        String id = started.remove(test.getUniqueId());
        if (id == null) {
            return;
        }
        ExecutionStatus status = result.getStatus() == TestExecutionResult.Status.SUCCESSFUL
                ? ExecutionStatus.PASSED : ExecutionStatus.FAILED;
        try {
            manager.orElseThrow().publishEnd(TestExecutionReport.of(id, status));
        } catch (RuntimeException e) {
            warn(e);
        }
    }

    private static void warn(RuntimeException error) {
        // Les messages des clients distants peuvent contenir des secrets.
        LOG.warn("Publication du résultat impossible ({})", error.getClass().getSimpleName());
    }
}
