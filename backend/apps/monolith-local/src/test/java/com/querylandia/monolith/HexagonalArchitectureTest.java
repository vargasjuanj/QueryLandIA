package com.querylandia.monolith;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.beans.factory.annotation.Autowired;

@AnalyzeClasses(packages = "com.querylandia", importOptions = ImportOption.DoNotIncludeTests.class)
class HexagonalArchitectureTest {

    @ArchTest
    static final ArchRule domainMustBePureJava = noClasses()
            .that()
            .resideInAPackage("..domain..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "org.springframework..",
                    "java.sql..",
                    "javax.sql..",
                    "tools.jackson..",
                    "com.fasterxml.jackson..",
                    "..infrastructure..",
                    "..application..");

    @ArchTest
    static final ArchRule applicationMustNotDependOnInfrastructure = noClasses()
            .that()
            .resideInAPackage("..application..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("..infrastructure..", "org.springframework.web..");

    @ArchTest
    static final ArchRule analyzerModuleMustBeIsolatedFromAiCoach = noClasses()
            .that()
            .resideInAPackage("com.querylandia.analyzer..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("com.querylandia.coach..");

    @ArchTest
    static final ArchRule aiCoachModuleMustBeIsolatedFromAnalyzer = noClasses()
            .that()
            .resideInAPackage("com.querylandia.coach..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("com.querylandia.analyzer..");

    @ArchTest
    static final ArchRule noFieldInjection = fields().should().notBeAnnotatedWith(Autowired.class);

    @ArchTest
    static final ArchRule controllersMustNotAccessPersistenceAdapters = noClasses()
            .that()
            .resideInAPackage("..web..")
            .should()
            .dependOnClassesThat()
            .haveNameMatching(".*persistence\\.(Postgres.*|ActiveReadOnlyConnectionRegistry)|javax\\.sql\\.DataSource");
}
