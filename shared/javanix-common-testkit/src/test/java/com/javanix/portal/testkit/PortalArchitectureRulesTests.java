package com.javanix.portal.testkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

/** Each rule against a sample that breaks it and a sample that keeps it (the samples are in {@code sample.bad} and {@code sample.good}). */
class PortalArchitectureRulesTests {

    private static final String BAD = "com.javanix.portal.testkit.sample.bad";
    private static final String GOOD = "com.javanix.portal.testkit.sample.good";

    private final JavaClasses bad = new ClassFileImporter().importPackages(BAD);
    private final JavaClasses good = new ClassFileImporter().importPackages(GOOD);

    @Test
    void aNativeQueryIsCaughtAndAJpqlQueryIsNot() {
        assertThatThrownBy(() -> PortalArchitectureRules.noNativeQueries().check(bad)).hasMessageContaining("native query");
        assertThatCode(() -> PortalArchitectureRules.noNativeQueries().check(good)).doesNotThrowAnyException();
    }

    @Test
    void anInterfaceWithOneImplementationIsCaught() {
        assertThatThrownBy(() -> PortalArchitectureRules.interfacesHaveMoreThanOneImplementation("com.javanix.portal.testkit.sample").check(bad))
                .hasMessageContaining("exactly one implementation");
        assertThatCode(() -> PortalArchitectureRules.interfacesHaveMoreThanOneImplementation("com.javanix.portal.testkit.sample").check(good))
                .doesNotThrowAnyException();
    }

    @Test
    void aParameterlessNowIsCaught() {
        assertThatThrownBy(() -> PortalArchitectureRules.timeComesFromAClock().check(bad)).hasMessageContaining("now()");
        assertThatCode(() -> PortalArchitectureRules.timeComesFromAClock().check(good)).doesNotThrowAnyException();
    }

    @Test
    void standardStreamsAreCaught() {
        assertThatThrownBy(() -> PortalArchitectureRules.noStandardStreams().check(bad)).isInstanceOf(AssertionError.class);
        assertThatCode(() -> PortalArchitectureRules.noStandardStreams().check(good)).doesNotThrowAnyException();
    }

    @Test
    void aNativeQueryThroughTheEntityManagerIsCaught() {
        assertThatThrownBy(() -> PortalArchitectureRules.noHandWrittenJdbc().check(bad)).hasMessageContaining("createNativeQuery");
        assertThatCode(() -> PortalArchitectureRules.noHandWrittenJdbc().check(good)).doesNotThrowAnyException();
    }

    @Test
    void aModuleRootClassNobodyOutsideUsesIsCaught() {
        assertThatThrownBy(() -> PortalArchitectureRules.moduleRootClassesAreUsedByAnotherModule(BAD).check(bad))
                .hasMessageContaining("is not used outside");
    }

    @Test
    void sharedCodeThatDependsOnAFeatureModuleIsCaught() {
        var both = new ClassFileImporter().importPackages(BAD, GOOD);
        assertThatThrownBy(() -> PortalArchitectureRules.sharedCodeDoesNotDependOnFeatureModules(BAD, GOOD).check(both))
                .isInstanceOf(AssertionError.class);
        assertThatCode(() -> PortalArchitectureRules.sharedCodeDoesNotDependOnFeatureModules(GOOD, BAD).check(both))
                .doesNotThrowAnyException();
    }

    @Test
    void everyRuleHasAFixedDescriptionBecauseFrozenStoresKeyOnIt() {
        assertThat(PortalArchitectureRules.noNativeQueries().getDescription())
                .isEqualTo("portal: no native queries (@Query with nativeQuery = true)");
        assertThat(PortalArchitectureRules.noHandWrittenJdbc().getDescription())
                .isEqualTo("portal: no hand-written JDBC and no native queries through the entity manager");
        assertThat(PortalArchitectureRules.interfacesHaveMoreThanOneImplementation("a.b").getDescription())
                .isEqualTo("portal: an interface has more than one implementation or is provided by the framework");
        assertThat(PortalArchitectureRules.moduleRootClassesAreUsedByAnotherModule("a.b").getDescription())
                .isEqualTo("portal: a module root class is used by another module");
        assertThat(PortalArchitectureRules.sharedCodeDoesNotDependOnFeatureModules("a.c", "a.b").getDescription())
                .isEqualTo("portal: shared code does not depend on feature modules");
        assertThat(PortalArchitectureRules.timeComesFromAClock().getDescription())
                .isEqualTo("portal: time comes from a Clock (no parameterless now())");
        assertThat(PortalArchitectureRules.constructorInjectionOnly().getDescription())
                .isEqualTo("portal: constructor injection only");
        assertThat(PortalArchitectureRules.noStandardStreams().getDescription())
                .isEqualTo("portal: no standard streams");
    }
}
