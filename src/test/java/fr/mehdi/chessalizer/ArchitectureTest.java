package fr.mehdi.chessalizer;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Règles de l'architecture hexagonale, vérifiées à chaque build.
 * <pre>
 *   web  →  application  →  domain  ←  infrastructure
 * </pre>
 * Le domaine ne dépend que de Java et de chesslib (choix assumé : librairie de calcul pur,
 * sans réseau ni disque). Voir docs/ARCHITECTURE.md.
 */
@AnalyzeClasses(packages = "fr.mehdi.chessalizer", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule domainOnlyUsesJavaAndChesslib = classes()
            .that().resideInAPackage("..domain..")
            .should().onlyDependOnClassesThat()
            .resideInAnyPackage("..domain..", "java..", "com.github.bhlangonijr.chesslib..")
            .because("le domaine est le cœur métier : ni Spring, ni application, ni adaptateurs");

    @ArchTest
    static final ArchRule applicationDoesNotKnowAdapters = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage("..infrastructure..", "..web..")
            .because("les cas d'usage ne passent que par les ports du domaine");

    @ArchTest
    static final ArchRule infrastructureOnlyImplementsTheDomain = noClasses()
            .that().resideInAPackage("..infrastructure..")
            .should().dependOnClassesThat().resideInAnyPackage("..application..", "..web..")
            .because("un adaptateur de sortie implémente un port du domaine, rien d'autre");

    @ArchTest
    static final ArchRule webDoesNotKnowInfrastructure = noClasses()
            .that().resideInAPackage("..web..")
            .should().dependOnClassesThat().resideInAPackage("..infrastructure..")
            .because("le web attrape les exceptions du domaine, pas celles des adaptateurs");

    @ArchTest
    static final ArchRule portsAreInterfaces = classes()
            .that().resideInAPackage("..domain.port..")
            .and().areNotAssignableTo(Throwable.class)
            .should().beInterfaces()
            .because("un port décrit un besoin ; son implémentation est un adaptateur");

    @ArchTest
    static final ArchRule domainServicesHaveNoState = classes()
            .that().resideInAPackage("..domain.service..")
            .should().notBeAnnotatedWith("org.springframework.stereotype.Component")
            .andShould().notBeAnnotatedWith("org.springframework.stereotype.Service")
            .because("les services du domaine sont créés par DomainServicesConfiguration");
}
