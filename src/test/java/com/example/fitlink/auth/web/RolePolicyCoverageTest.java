package com.example.fitlink.auth.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every endpoint the application actually exposes must be covered by a
 * {@link RolePolicy} rule.
 *
 * <h2>Why this test carries most of the risk of the whole feature</h2>
 * RoleGuard fails closed: an endpoint no rule matches is refused. That is the
 * property worth having, and it is also the one that can take a working feature
 * off the air — a family this policy forgot would 403 in production for
 * everybody, and the symptom would look like a broken screen rather than an
 * authorisation bug. Enumerating the real surface and asserting coverage moves
 * that failure from a user's browser to this build.
 *
 * <h2>Enumerated by reflection, not by reading the source</h2>
 * The controllers are scanned off the classpath and their merged mapping
 * annotations read, so this sees exactly what Spring will register — including
 * endpoints added after this test was written, which is the population that
 * matters. A source-parsing version would drift, and a {@code @SpringBootTest}
 * version would need a database this suite deliberately does not have.
 */
class RolePolicyCoverageTest {

    private record Endpoint(String verb, String path, String where) {}

    private static final List<String> VERBS =
            List.of("GET", "POST", "PUT", "PATCH", "DELETE");

    private static List<Endpoint> scan() {
        var provider = new ClassPathScanningCandidateComponentProvider(false);
        provider.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        provider.addIncludeFilter(new AnnotationTypeFilter(Controller.class));

        List<Endpoint> found = new ArrayList<>();
        for (BeanDefinition bd : provider.findCandidateComponents("com.example.fitlink")) {
            Class<?> type;
            try {
                type = Class.forName(bd.getBeanClassName());
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException(e);
            }
            RequestMapping atClass =
                    AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping.class);
            String[] prefixes = atClass == null || atClass.path().length == 0
                    ? new String[]{""} : atClass.path();

            for (Method m : type.getDeclaredMethods()) {
                RequestMapping atMethod =
                        AnnotatedElementUtils.findMergedAnnotation(m, RequestMapping.class);
                if (atMethod == null) continue;

                String[] subs = atMethod.path().length == 0 ? new String[]{""} : atMethod.path();
                Set<String> verbs = new LinkedHashSet<>();
                for (var rm : atMethod.method()) verbs.add(rm.name());
                if (verbs.isEmpty()) verbs.addAll(VERBS);

                for (String prefix : prefixes) {
                    for (String sub : subs) {
                        String full = (prefix + sub).replace("//", "/");
                        if (!full.startsWith("/api")) continue;   // guard covers /api/**
                        for (String v : verbs) {
                            found.add(new Endpoint(v, full,
                                    type.getSimpleName() + "#" + m.getName()));
                        }
                    }
                }
            }
        }
        return found;
    }

    /** {@code /api/clients/{id}/diet} → {@code /api/clients/1/diet}, for AntPathMatcher. */
    private static String concrete(String template) {
        return template.replaceAll("\\{[^}]+}", "1");
    }

    @Test
    @DisplayName("the scan finds the whole controller surface, so a pass means something")
    void scanIsNotEmpty() {
        assertThat(scan()).hasSizeGreaterThan(250);
    }

    @Test
    @DisplayName("every exposed endpoint is covered by a role rule")
    void everyEndpointHasARule() {
        List<String> uncovered = scan().stream()
                .filter(e -> RolePolicy.rolesFor(e.verb(), concrete(e.path())).isEmpty())
                .map(e -> e.verb() + " " + e.path() + "   (" + e.where() + ")")
                .distinct()
                .sorted()
                .toList();

        assertThat(uncovered)
                .as("Endpoints with no RolePolicy rule would be refused for every "
                        + "non-admin caller. Add a rule for each, or a family default.")
                .isEmpty();
    }

    @Test
    @DisplayName("an endpoint outside every family is denied rather than allowed")
    void unknownEndpointFailsClosed() {
        assertThat(RolePolicy.rolesFor("POST", "/api/something-nobody-wrote-a-rule-for"))
                .isEmpty();
    }
}
