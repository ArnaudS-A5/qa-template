package com.example.qa.reporting;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.ServiceLoader;

import net.serenitybdd.annotations.WithTag;
import net.serenitybdd.annotations.WithTags;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.UniqueId;
import org.junit.platform.engine.support.descriptor.AbstractTestDescriptor;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;

import static org.junit.jupiter.api.Assertions.*;

class ReportingListenerTest {
    @WithTags({@WithTag("other:skip"), @WithTag("caseReference:1042"), @WithTag("caseReference:1043")})
    void multipleReferences() {}

    @WithTag(type = "caseReference", name = "ABC")
    void neutral() {}

    @WithTag("other:1042")
    void unrelated() {}

    void untagged() {}

    private TestIdentifier test(String name) throws ReflectiveOperationException {
        var source = MethodSource.from(getClass().getDeclaredMethod(name));
        return TestIdentifier.from(new AbstractTestDescriptor(UniqueId.forEngine(name), name, source) {
            @Override
            public Type getType() {
                return Type.TEST;
            }
        });
    }

    public static final class FakeAdapter implements ReportingManager {
        @Override
        public void publishStart(String id) { throw new AssertionError(id); }

        @Override
        public void publishEnd(TestExecutionReport result) { throw new AssertionError(result); }
    }

    @Test
    void discoversOnlyEnabledAdapter(@TempDir Path root) throws Exception {
        Path services = Files.createDirectories(root.resolve("META-INF/services"));
        Files.writeString(services.resolve(ReportingManager.class.getName()), FakeAdapter.class.getName());
        try (var loader = new URLClassLoader(new URL[]{root.toUri().toURL()}, getClass().getClassLoader())) {
            assertTrue(ReportingListener.discover(loader, () -> false).isEmpty());
            assertInstanceOf(FakeAdapter.class, ReportingListener.discover(loader, () -> true).orElseThrow());
        }
    }

    @Test
    void fileReplacesTagsAndRejectsDuplicateKeys(@TempDir Path root) throws Exception {
        Path csv = root.resolve("mapping.csv");
        String row = getClass().getName() + "#untagged(),\"project,instance/42\"\n";
        Files.writeString(csv, "test,target\n" + row);
        List<String> events = new ArrayList<>();
        var listener = new ReportingListener(Optional.of(new ReportingManager() {
            @Override
            public void publishStart(String id) { events.add(id); }

            @Override
            public void publishEnd(TestExecutionReport result) { events.add(result.caseReference()); }
        }), ReportingMapping.fromFile(csv));
        var test = test("untagged");
        listener.executionStarted(test("neutral"));
        listener.executionStarted(test);
        listener.executionFinished(test, TestExecutionResult.successful());
        assertEquals(List.of("project,instance/42", "project,instance/42"), events);
        Files.writeString(csv, "test,target\n" + row + row);
        var source = MethodSource.from(getClass().getDeclaredMethod("untagged"));
        assertTrue(ReportingMapping.fromFile(csv).apply(source).isEmpty());
    }

    @Test
    void autoRegisteredAndInertWithoutProvider() throws ReflectiveOperationException {
        var listener = ServiceLoader.load(TestExecutionListener.class).stream()
                .filter(p -> p.type() == ReportingListener.class).findFirst().orElseThrow().get();
        var tagged = test("neutral");
        listener.executionStarted(tagged);
        listener.executionFinished(tagged, TestExecutionResult.successful());
        assertTrue(ServiceLoader.load(ReportingManager.class).findFirst().isEmpty());
    }

    @Test
    void interleavedTestsAreIndependentEvenWhenStartFails() throws ReflectiveOperationException {
        List<String> events = new ArrayList<>();
        var listener = new ReportingListener(Optional.of(new ReportingManager() {
            @Override
            public void publishStart(String id) {
                events.add(id);
                if (id.equals("1042")) {
                    throw new IllegalStateException();
                }
            }

            @Override
            public void publishEnd(TestExecutionReport result) {
                events.add(result.caseReference() + "-" + result.status());
            }
        }));
        var first = test("multipleReferences");
        var second = test("neutral");
        var ignored = test("unrelated");
        listener.executionStarted(first);
        listener.executionStarted(ignored);
        listener.executionStarted(second);
        listener.executionFinished(ignored, TestExecutionResult.successful());
        listener.executionFinished(second, TestExecutionResult.successful());
        listener.executionFinished(first, TestExecutionResult.failed(new AssertionError()));
        assertEquals(List.of("1042", "ABC", "ABC-PASSED", "1042-FAILED"), events);
    }
}
