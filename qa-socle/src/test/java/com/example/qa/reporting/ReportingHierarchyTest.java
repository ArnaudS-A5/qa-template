package com.example.qa.reporting;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.serenitybdd.annotations.WithTag;
import org.junit.jupiter.api.Test;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.UniqueId;
import org.junit.platform.engine.support.descriptor.AbstractTestDescriptor;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.TestIdentifier;

@WithTag("caseReference:PROSPECT-01")
class ReportingHierarchyTest {
    void fromClass() {}

    @WithTag("caseReference:CONTRAT-02")
    void fromMethod() {}

    @Test
    void methodReferenceOverridesClassReference() throws ReflectiveOperationException {
        List<String> events = new ArrayList<>();
        var listener = new ReportingListener(Optional.of(new ReportingManager() {
            public void publishStart(String reference) { events.add(reference); }
            public void publishEnd(TestExecutionReport report) { events.add(report.caseReference()); }
        }));
        for (String name : List.of("fromClass", "fromMethod")) {
            var source = MethodSource.from(getClass().getDeclaredMethod(name));
            var test = TestIdentifier.from(new AbstractTestDescriptor(UniqueId.forEngine(name), name, source) {
                @Override public Type getType() { return Type.TEST; }
            });
            listener.executionStarted(test);
            listener.executionFinished(test, TestExecutionResult.successful());
        }
        assertEquals(List.of("PROSPECT-01", "PROSPECT-01", "CONTRAT-02", "CONTRAT-02"), events);
    }
}
