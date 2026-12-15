package com.example.qa.architecture;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import fixtures.architecture.ForbiddenUsage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ArchitectureRulesTest {
    @Test
    void detecteLesTroisAccesSerenityMaisAccepteWebEtLesHomonymes() {
        var importer = new ClassFileImporter();
        var result = QaArchitectureTest.PAGE_OBJECTS.evaluate(importer.importClasses(ForbiddenUsage.Page.class));
        org.junit.jupiter.api.Assertions.assertEquals(3, result.getFailureReport().getDetails().size());
        QaArchitectureTest.PAGE_OBJECTS.check(importer.importClasses(ForbiddenUsage.ValidPage.class));
    }

    @Test
    void pagesUseInheritedSynchronizationForAllProfiles() {
        var importer = new ClassFileImporter();
        var result = QaArchitectureTest.INHERITED_WEB.evaluate(
                importer.importClasses(ForbiddenUsage.RecreatedWebPage.class));
        org.junit.jupiter.api.Assertions.assertEquals(2, result.getFailureReport().getDetails().size());
        QaArchitectureTest.INHERITED_WEB.check(importer.importClasses(ForbiddenUsage.ValidPage.class));
    }

    @Test
    void socle() {
        new QaArchitectureTest().architecture();
    }

    @Test
    void refuseEtatPartageEtExtensionInterne() {
        var classes = new ClassFileImporter().importClasses(ForbiddenUsage.class);
        assertTrue(QaArchitectureTest.STATIC_FIELDS.evaluate(classes).hasViolation());
        assertTrue(QaArchitectureTest.LOGGING.evaluate(classes).hasViolation());
        assertTrue(QaArchitectureTest.FACADE.evaluate(classes).hasViolation());
    }
}
