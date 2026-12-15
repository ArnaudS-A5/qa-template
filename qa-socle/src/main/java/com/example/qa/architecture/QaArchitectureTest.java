package com.example.qa.architecture;

import com.example.qa.page.QaPageObject;
import com.example.qa.sync.WebSync;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClasses;
import net.serenitybdd.core.pages.PageObject;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/** Contrat D19. Découvert par Surefire chez le consommateur et invoqué par le test du socle. */
class QaArchitectureTest {
    static final ArchRule STATIC_FIELDS = fields().that().areStatic().should().beFinal()
            .because("un test ne doit pas modifier l'état partagé des autres tests")
            .allowEmptyShould(true);
    static final ArchRule LOGGING = noClasses().that().resideOutsideOfPackage("com.example.qa.log..")
            .should().dependOnClassesThat().resideInAnyPackage("ch.qos.logback..")
            .because("les tests journalisent via SLF4J").allowEmptyShould(true);
    static final ArchRule FACADE = noClasses().that().resideOutsideOfPackage("com.example.qa..")
            .should().dependOnClassesThat().haveNameMatching(
                    "com[.]example[.]qa[.](failure[.].*|log[.].*|reporting[.]ReportingListener|sync[.]SoftAssertionExtension|architecture[.].*)")
            .because("les extensions techniques ne font pas partie de la façade").allowEmptyShould(true);

    static final ArchRule PAGE_OBJECTS = noClasses().should().callMethodWhere(
            DescribedPredicate.describe("appeler $, find ou element de PageObject", call ->
                    switch (call.getTarget().getName()) {
                        case "$", "find", "element" -> call.getTarget().resolveMember()
                                .map(method -> method.getOwner().isEquivalentTo(PageObject.class))
                                .orElse(false);
                        default -> false;
                    }))
            .because("utiliser web dans QaPageObject pour conserver la synchronisation du socle");

    // La page hérite de web et web(profil). Ne pas recréer la façade dans chaque page.
    static final ArchRule INHERITED_WEB = noClasses().that().areAssignableTo(QaPageObject.class)
            .and().doNotHaveFullyQualifiedName(QaPageObject.class.getName())
            .should().callConstructorWhere(DescribedPredicate.describe("construire un WebSync",
                    call -> call.getTargetOwner().isEquivalentTo(WebSync.class)))
            .because("utiliser web ou web(profil) hérités de QaPageObject")
            .allowEmptyShould(true);

    @Test
    void architecture() {
        String root = System.getProperty("qa.archunit.basePackage", "com.example.qa");
        if (root.isBlank()) {
            throw new AssertionError("qa.archunit.basePackage doit désigner le package racine des tests");
        }
        JavaClasses classes = new ClassFileImporter().importPackages(root);
        if (classes.isEmpty()) {
            throw new AssertionError("Aucune classe sous " + root + " : vérifier qa.archunit.basePackage");
        }
        check("staticFields", STATIC_FIELDS, classes);
        check("logging", LOGGING, classes);
        check("facade", FACADE, classes);
        check("pageObjects", PAGE_OBJECTS, classes);
        check("pageObjects", INHERITED_WEB, classes);
    }

    private static void check(String key, ArchRule rule, JavaClasses classes) {
        String property = "qa.archunit." + key;
        if ("false".equalsIgnoreCase(System.getProperty(property))) {
            System.err.println("Contrôle désactivé : " + property + "=false");
            return;
        }
        rule.check(classes);
    }
}
