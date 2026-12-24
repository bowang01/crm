package nz.co.fernwork.crm;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.MappedSuperclass;
import java.util.List;
import java.util.Map;
import nz.co.fernwork.crm.shared.persistence.TenantContext;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.data.repository.Repository;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Service;

/**
 * Structure rules from docs/architecture.md, including the business modules: what each may use, and
 * that other modules are used only through their spi package.
 */
@AnalyzeClasses(packages = "nz.co.fernwork.crm", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTests {

    @ArchTest
    static final ArchRule controllersDoNotUseRepositories = noClasses()
            .that()
            .areMetaAnnotatedWith(Controller.class)
            .should()
            .dependOnClassesThat()
            .areAssignableTo(Repository.class)
            .orShould()
            .dependOnClassesThat()
            .areAssignableTo(EntityManager.class)
            .because("controllers call services and queries; data access stays behind them")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule controllersDoNotReturnEntities = methods()
            .that()
            .areDeclaredInClassesThat()
            .areMetaAnnotatedWith(Controller.class)
            .should(notReturnAnEntity())
            .because("the API returns records, never entities")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule repositoriesArePackagePrivate = classes()
            .that()
            .areAssignableTo(Repository.class)
            .should()
            .notBePublic()
            .because("only the model's own package may use its repository")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule servicesEndWithService = classes()
            .that()
            .areAnnotatedWith(Service.class)
            .should()
            .haveSimpleNameEndingWith("Service")
            .because("a service is named after what it manages, e.g. CustomerService")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule classesNamedServiceAreServices = classes()
            .that()
            .haveSimpleNameEndingWith("Service")
            .and()
            .areNotInterfaces()
            .should()
            .beAnnotatedWith(Service.class)
            .because("a class named ...Service is a Spring @Service, so the name always means the same thing")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule requestsAndResponsesLiveInDto = classes()
            .that()
            .haveNameMatching(".*\\.[^.$]+(Request|Response)")
            .should()
            .resideInAPackage("..dto..")
            .because("the records the API takes and returns sit in the model's dto package (docs/architecture.md)")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule dtoPackagesHoldOnlyRecords = classes()
            .that()
            .resideInAPackage("..dto..")
            .should()
            .beRecords()
            .because("requests and responses are records (AGENTS.md)")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule listenerImplementationsEndWithTheListenerName = classes()
            .that()
            .areNotInterfaces()
            .should(endWithTheNameOfEachListenerTheyImplement())
            .because("the name shows when the class is called, e.g. DefaultSettingsTenantCreatedListener"
                    + " (docs/architecture.md)")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule interfacesDoNotEndWithService = noClasses()
            .that()
            .areInterfaces()
            .should()
            .haveSimpleNameEndingWith("Service")
            .because("services are classes without an interface; a callback interface ends in Listener and an"
                    + " outside system is named after what it does, e.g. EmailSender (docs/architecture.md)")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule entitiesHaveNoPublicSetters = methods()
            .that()
            .areDeclaredInClassesThat()
            .areAnnotatedWith(Entity.class)
            .or()
            .areDeclaredInClassesThat()
            .areAnnotatedWith(MappedSuperclass.class)
            .or()
            .areDeclaredInClassesThat()
            .areAnnotatedWith(Embeddable.class)
            .and()
            .haveNameStartingWith("set")
            .should()
            .notBePublic()
            .because("state changes go through methods that hold the business rules")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule noJackson2 = noClasses()
            .should()
            .dependOnClassesThat(resideInAPackage("com.fasterxml.jackson..")
                    .and(not(resideInAPackage("com.fasterxml.jackson.annotation.."))))
            .because("Spring Boot 4 uses Jackson 3 (tools.jackson); only the annotations stay in"
                    + " com.fasterxml.jackson.annotation")
            .allowEmptyShould(true);

    private static final String ROOT = "nz.co.fernwork.crm";

    /** The "May use" column of the module table in docs/architecture.md. */
    private static final Map<String, List<String>> MAY_USE = Map.ofEntries(
            Map.entry("shared", List.of()),
            Map.entry("tenancy", List.of("shared")),
            Map.entry("settings", List.of("shared", "tenancy")),
            Map.entry("pool", List.of("shared", "tenancy", "settings")),
            Map.entry("sales", List.of("shared", "tenancy", "settings", "pool")),
            Map.entry("activities", List.of("shared", "tenancy", "sales")),
            Map.entry(
                    "compliance",
                    List.of(
                            "shared",
                            "tenancy",
                            "sales",
                            "activities",
                            "pool",
                            "messaging",
                            "inbox",
                            "campaigns",
                            "calendar",
                            "invoicing",
                            "delivery")),
            Map.entry("messaging", List.of("shared", "tenancy", "settings", "sales", "activities", "calendar")),
            Map.entry(
                    "inbox",
                    List.of("shared", "tenancy", "settings", "sales", "activities", "pool", "messaging", "calendar")),
            Map.entry("imports", List.of("shared", "tenancy", "settings", "sales")),
            Map.entry("campaigns", List.of("shared", "tenancy", "settings", "sales", "messaging")),
            Map.entry("calendar", List.of("shared", "tenancy", "settings", "sales", "activities")),
            Map.entry("invoicing", List.of("shared", "tenancy", "settings", "sales", "activities", "messaging")),
            Map.entry("delivery", List.of("shared", "tenancy", "settings", "sales", "activities", "messaging")));

    @ArchTest
    static void modulesUseOnlyTheModulesTheyMay(JavaClasses classes) {
        MAY_USE.forEach((module, allowed) -> {
            for (String other : MAY_USE.keySet()) {
                if (other.equals(module) || allowed.contains(other)) {
                    continue;
                }
                noClasses()
                        .that()
                        .resideInAPackage(ROOT + "." + module + "..")
                        .should()
                        .dependOnClassesThat()
                        .resideInAPackage(ROOT + "." + other + "..")
                        .because(module + " may use only " + allowed)
                        .allowEmptyShould(true)
                        .check(classes);
            }
        });
    }

    @ArchTest
    static void otherModulesUseOnlyTheSpiPackage(JavaClasses classes) {
        for (String module : MAY_USE.keySet()) {
            if (module.equals("shared")) {
                continue;
            }
            noClasses()
                    .that()
                    .resideOutsideOfPackage(ROOT + "." + module + "..")
                    .should()
                    .dependOnClassesThat(resideInAPackage(ROOT + "." + module + "..")
                            .and(not(resideInAPackage(ROOT + "." + module + ".spi.."))))
                    .because("modules work together only through the spi package of the other module")
                    .allowEmptyShould(true)
                    .check(classes);
        }
    }

    @ArchTest
    static final ArchRule onlyTenancyDecidesTheTenant = noClasses()
            .that()
            .resideOutsideOfPackages(ROOT + ".tenancy..", ROOT + ".shared.persistence..", ROOT + ".shared.security..")
            .and(not(DescribedPredicate.describe(
                    "run a JobRunr background job",
                    (JavaClass javaClass) -> javaClass.getMethods().stream()
                            .anyMatch(method -> method.isAnnotatedWith(org.jobrunr.jobs.annotations.Job.class)))))
            .should()
            .callMethod(TenantContext.class, "bind", java.util.UUID.class)
            .orShould()
            .callMethod(CurrentUser.class, "bind", java.util.UUID.class, java.util.Optional.class)
            .orShould()
            .dependOnClassesThat()
            .areAssignableTo(TenantTransactionRunner.class)
            .because(
                    "the current tenant comes only from the session; a background job (a class with a JobRunr @Job method) carries"
                            + " the tenant id it works for (docs/architecture.md)");

    @ArchTest
    static final ArchRule onlyReviewedPublicWorkRunsForAKeyTenant = noClasses()
            .that()
            .resideOutsideOfPackages(ROOT + ".pool..", ROOT + ".inbox..", ROOT + ".tenancy..")
            .and()
            .doNotHaveFullyQualifiedName(ROOT + ".sales.quote.QuoteAnswerService")
            .and()
            .doNotHaveFullyQualifiedName(ROOT + ".delivery.review.ReviewAnswerService")
            .and()
            .doNotHaveFullyQualifiedName(ROOT + ".campaigns.campaign.CampaignUnsubscribeService")
            .and()
            .doNotHaveFullyQualifiedName(ROOT + ".campaigns.campaign.CampaignBroadcastDeliveryListener")
            .should()
            .dependOnClassesThat()
            .haveFullyQualifiedName(ROOT + ".tenancy.spi.TenantWorkService")
            .because("TenantWorkService binds a tenant that came from an intake key, not from the session;"
                    + " only the reviewed pool, inbox, campaign, quote answer and review answer entry points may do that"
                    + " (docs/adr/0006-pool-intake.md, 0007, 0008, 0010)");

    @ArchTest
    static final ArchRule onlyReviewedWorkActsAsAMember = noClasses()
            .that()
            .resideOutsideOfPackage(ROOT + ".tenancy..")
            .and()
            .doNotHaveFullyQualifiedName(ROOT + ".sales.quote.QuoteAnswerService")
            .and()
            .doNotHaveFullyQualifiedName(ROOT + ".delivery.review.ReviewRequestJob")
            .and()
            .doNotHaveFullyQualifiedName(ROOT + ".sales.lead.AutoAssignPoolEnquiryArrivedListener")
            .should()
            .dependOnClassesThat()
            .haveFullyQualifiedName(ROOT + ".tenancy.spi.ActingMemberService")
            .because("ActingMemberService runs work as a member who did not sign in; only the reviewed quote answer,"
                    + " review request and automatic pool assignment may do that (docs/adr/0010-delivery-wrap-up.md,"
                    + " 0011)");

    /**
     * Fails when a class implements one of our interfaces ending in Listener but its name does not end
     * with that interface's name. Interfaces from libraries (e.g. Spring's ApplicationListener) are left
     * alone.
     */
    private static ArchCondition<JavaClass> endWithTheNameOfEachListenerTheyImplement() {
        return new ArchCondition<>("end with the name of each Listener interface they implement") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                for (JavaClass listener : javaClass.getRawInterfaces()) {
                    boolean ourListener = listener.getPackageName().startsWith(ROOT)
                            && listener.getSimpleName().endsWith("Listener");
                    if (ourListener && !javaClass.getSimpleName().endsWith(listener.getSimpleName())) {
                        events.add(SimpleConditionEvent.violated(
                                javaClass,
                                javaClass.getName() + " implements " + listener.getSimpleName()
                                        + " but its name does not end with " + listener.getSimpleName()));
                    }
                }
            }
        };
    }

    /** Fails when the return type, or any type argument in it (List, Page, ResponseEntity...), is an entity. */
    private static ArchCondition<JavaMethod> notReturnAnEntity() {
        return new ArchCondition<>("not return an entity, also not inside a generic type") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                for (JavaClass type : method.getReturnType().getAllInvolvedRawTypes()) {
                    if (type.isAnnotatedWith(Entity.class)) {
                        events.add(SimpleConditionEvent.violated(
                                method, method.getFullName() + " returns entity " + type.getName()));
                    }
                }
            }
        };
    }
}
