package com.javanix.portal.testkit;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.GeneralCodingRules;
import java.time.temporal.Temporal;

/**
 * The review rules of the portal apps that a machine can check (each app's {@code docs/REVIEW_LESSONS.md} lists the rest),
 * as parameterised {@link ArchRule}s. The app checks them in its own {@code ArchitectureTests} against its classes
 * (excluding test classes), freezing a rule with ArchUnit's {@code FreezingArchRule} when it must start with known
 * violations:
 * <pre>{@code
 * private final JavaClasses classes = new ClassFileImporter()
 *         .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages(BASE);
 *
 * @Test void noNativeQueries() { PortalArchitectureRules.noNativeQueries().check(classes); }
 * }</pre>
 * Nothing here needs Spring Data, MapStruct or Modulith on the compile path: annotations and supertypes are matched by name.
 */
public final class PortalArchitectureRules {

    /*
     * The descriptions are fixed text on purpose. ArchUnit's FreezingArchRule keys its store on the description, and a
     * description rendered from the rule's predicates changes with the ArchUnit version and with how a class name is
     * written, which silently orphans the frozen violations. Changing one of these strings is a breaking change of the
     * library: every app with a frozen store would have to regenerate it.
     */
    public static final String NO_NATIVE_QUERIES = "portal: no native queries (@Query with nativeQuery = true)";
    public static final String NO_HAND_WRITTEN_JDBC = "portal: no hand-written JDBC and no native queries through the entity manager";
    public static final String INTERFACES_HAVE_MORE_THAN_ONE_IMPLEMENTATION =
            "portal: an interface has more than one implementation or is provided by the framework";
    public static final String MODULE_ROOT_CLASSES_ARE_USED = "portal: a module root class is used by another module";
    public static final String SHARED_CODE_DOES_NOT_DEPEND_ON_FEATURES = "portal: shared code does not depend on feature modules";
    public static final String TIME_COMES_FROM_A_CLOCK = "portal: time comes from a Clock (no parameterless now())";
    public static final String CONSTRUCTOR_INJECTION_ONLY = "portal: constructor injection only";
    public static final String NO_STANDARD_STREAMS = "portal: no standard streams";

    private static final String QUERY = "org.springframework.data.jpa.repository.Query";
    private static final String REPOSITORY = "org.springframework.data.repository.Repository";
    private static final String MAPPER = "org.mapstruct.Mapper";

    private PortalArchitectureRules() {
    }

    /** JPA derived queries, JPQL, {@code @Lock} and {@code @Modifying} cover what we need; raw SQL stays in Flyway. */
    public static ArchRule noNativeQueries() {
        return methods().that().areAnnotatedWith(QUERY).should(notNative()).allowEmptyShould(true).as(NO_NATIVE_QUERIES);
    }

    /** No hand-written JDBC and no native query through the entity manager in main code. */
    public static ArchRule noHandWrittenJdbc() {
        return noClasses().should().dependOnClassesThat().haveFullyQualifiedName("org.springframework.jdbc.core.JdbcTemplate")
                .orShould().dependOnClassesThat().haveFullyQualifiedName("org.springframework.jdbc.core.simple.JdbcClient")
                .orShould().callMethodWhere(DescribedPredicate.describe("creates a native query", call ->
                        call.getName().equals("createNativeQuery")))
                .as(NO_HAND_WRITTEN_JDBC);
    }

    /**
     * An interface with a single implementation is a layer, not an abstraction. Repositories and HTTP clients have no
     * implementing class of ours, the generated contract lives in {@code ..api..}, MapStruct generates the single
     * implementation of a mapper.
     */
    public static ArchRule interfacesHaveMoreThanOneImplementation(String basePackage) {
        return classes().that().areInterfaces()
                .and().areNotAnnotations()
                .and().resideOutsideOfPackage(basePackage + ".api..")
                .and().areNotAssignableTo(REPOSITORY)
                .and().areNotAnnotatedWith(MAPPER)
                .should(notHaveExactlyOneImplementation()).as(INTERFACES_HAVE_MORE_THAN_ONE_IMPLEMENTATION);
    }

    /** The module root is the published API: a top-level class there that nothing outside the module uses belongs in a sub-package. */
    public static ArchRule moduleRootClassesAreUsedByAnotherModule(String... modulePackages) {
        return classes().that().resideInAnyPackage(modulePackages)
                .and().areTopLevelClasses()
                .and().haveSimpleNameNotEndingWith("package-info")
                .should(beUsedOutsideItsModule()).allowEmptyShould(true).as(MODULE_ROOT_CLASSES_ARE_USED);
    }

    /** Shared code must not know the feature modules. */
    public static ArchRule sharedCodeDoesNotDependOnFeatureModules(String sharedPackage, String... modulePackages) {
        return noClasses().that().resideInAPackage(sharedPackage + "..")
                .should().dependOnClassesThat().resideInAnyPackage(withSubpackages(modulePackages))
                .as(SHARED_CODE_DOES_NOT_DEPEND_ON_FEATURES);
    }

    /** Dates and times are pinned by a Clock: {@code now()} without a parameter cannot be tested. */
    public static ArchRule timeComesFromAClock() {
        return noClasses().should().callMethodWhere(DescribedPredicate.describe("is a parameterless now()", call ->
                call.getName().equals("now") && call.getTarget().getRawParameterTypes().isEmpty()
                        && call.getTargetOwner().isAssignableTo(Temporal.class)))
                .as(TIME_COMES_FROM_A_CLOCK);
    }

    public static ArchRule constructorInjectionOnly() {
        return GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION.as(CONSTRUCTOR_INJECTION_ONLY);
    }

    public static ArchRule noStandardStreams() {
        return GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS.as(NO_STANDARD_STREAMS);
    }

    private static String[] withSubpackages(String[] packages) {
        var result = new String[packages.length];
        for (int i = 0; i < packages.length; i++) {
            result[i] = packages[i].endsWith("..") ? packages[i] : packages[i] + "..";
        }
        return result;
    }

    private static ArchCondition<JavaMethod> notNative() {
        return new ArchCondition<>("not be a native query") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                boolean nativeQuery = method.tryGetAnnotationOfType(QUERY)
                        .flatMap(a -> a.tryGetExplicitlyDeclaredProperty("nativeQuery"))
                        .map(Boolean.TRUE::equals).orElse(false);
                events.add(new SimpleConditionEvent(method, !nativeQuery, method.getFullName() + " is a native query"));
            }
        };
    }

    private static ArchCondition<JavaClass> notHaveExactlyOneImplementation() {
        return new ArchCondition<>("not have exactly one implementation") {
            @Override
            public void check(JavaClass type, ConditionEvents events) {
                long implementations = type.getAllSubclasses().stream().filter(c -> !c.isInterface()).count();
                events.add(new SimpleConditionEvent(type, implementations != 1,
                        type.getName() + " has exactly one implementation"));
            }
        };
    }

    private static ArchCondition<JavaClass> beUsedOutsideItsModule() {
        return new ArchCondition<>("be used outside its module") {
            @Override
            public void check(JavaClass type, ConditionEvents events) {
                String module = type.getPackageName();
                boolean used = type.getDirectDependenciesToSelf().stream()
                        .map(d -> d.getOriginClass().getPackageName())
                        .anyMatch(p -> !p.equals(module) && !p.startsWith(module + "."));
                events.add(new SimpleConditionEvent(type, used, type.getName() + " is not used outside " + module));
            }
        };
    }
}
