package com.ajoring.api;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.library.dependencies.SliceAssignment;
import com.tngtech.archunit.library.dependencies.SliceIdentifier;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RestController;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * The boundary test for the modular monolith (blueprint milestone 9). It locks
 * in the package-by-feature structure: feature slices stay free of cycles,
 * controllers remain entry points nothing else depends on, the shared kernel
 * stays free of feature dependencies, and injection stays constructor-based.
 *
 * <p>{@code account} and {@code ledger} are deliberately treated as one
 * {@code core} slice: the double-entry ledger and the accounts it posts against
 * are one tightly-coupled bounded context, so their mutual dependency is
 * accepted - but any <em>new</em> cycle between other features still fails.
 */
class ArchitectureTest {

    private static final String ROOT = "com.ajoring.api";
    private static JavaClasses classes;

    @BeforeAll
    static void importProductionClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(ROOT);
    }

    /** Feature slices must be free of cycles (account + ledger merged as "core"). */
    @Test
    void feature_slices_are_free_of_cycles() {
        slices().assignedFrom(featureSlices())
                .should().beFreeOfCycles()
                .check(classes);
    }

    /** Nothing may depend on a controller: controllers are HTTP entry points only. */
    @Test
    void controllers_are_not_depended_on() {
        DescribedPredicate<JavaClass> ourControllers = DescribedPredicate.describe(
                "application controllers",
                c -> c.getPackageName().startsWith(ROOT + ".") && c.getSimpleName().endsWith("Controller"));
        noClasses()
                .that().haveSimpleNameNotEndingWith("Controller")
                .should().dependOnClassesThat(ourControllers)
                .because("controllers are entry points invoked by Spring MVC, not by application code")
                .check(classes);
    }

    /** The shared kernel is infrastructure: it must not depend on any feature. */
    @Test
    void shared_kernel_does_not_depend_on_features() {
        noClasses()
                .that().resideInAPackage("..shared..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        ROOT + ".account..", ROOT + ".audit..", ROOT + ".auth..",
                        ROOT + ".idempotency..", ROOT + ".ledger..", ROOT + ".loan..",
                        ROOT + ".member..", ROOT + ".notification..", ROOT + ".payments..",
                        ROOT + ".report..", ROOT + ".settings..", ROOT + ".withdrawal..")
                .because("shared is the common kernel; features depend on it, never the reverse")
                .check(classes);
    }

    /** Spring MVC controllers are named *Controller and live in a feature package. */
    @Test
    void rest_controllers_follow_naming_and_placement() {
        classes()
                .that().areAnnotatedWith(RestController.class)
                .should().haveSimpleNameEndingWith("Controller")
                .andShould().resideOutsideOfPackage("..shared..")
                .check(classes);
    }

    /** Injection is constructor-based: no field-level @Autowired anywhere. */
    @Test
    void no_field_injection() {
        noFieldsAutowired().check(classes);
    }

    private static com.tngtech.archunit.lang.ArchRule noFieldsAutowired() {
        return fields()
                .should().notBeAnnotatedWith(Autowired.class)
                .because("the project injects dependencies through constructors, not fields");
    }

    private static SliceAssignment featureSlices() {
        return new SliceAssignment() {
            @Override
            public SliceIdentifier getIdentifierOf(JavaClass javaClass) {
                String pkg = javaClass.getPackageName();
                if (!pkg.startsWith(ROOT + ".") && !pkg.equals(ROOT)) {
                    return SliceIdentifier.ignore();
                }
                String rest = pkg.equals(ROOT) ? "" : pkg.substring(ROOT.length() + 1);
                String feature = rest.isEmpty() ? "app" : rest.split("\\.")[0];
                if (feature.equals("account") || feature.equals("ledger")) {
                    return SliceIdentifier.of("core");
                }
                return SliceIdentifier.of(feature);
            }

            @Override
            public String getDescription() {
                return "feature slices of com.ajoring.api (account + ledger = core)";
            }
        };
    }
}
