package com.example.fitlink.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every bean-validation constraint says, in words a person can act on, what is
 * wrong.
 *
 * <p>{@link GlobalExceptionHandler#handleValidationFailure} returns each failed
 * constraint's own message and nothing else, so a constraint left on its
 * default template would reach a screen as "must not be blank", with no
 * subject. Before 2026-09-14 the handler prefixed the field name instead, and
 * the admin click-through read "discountValue must be greater than 0.0"
 * (HANDOFF §0.0).
 */
class ValidationMessageCoverageTest {

    /** 57 constraints when this was written. A scan that finds fewer is broken,
     *  and would otherwise pass by finding nothing. */
    private static final int FLOOR = 57;

    @Test
    void everyConstraintCarriesItsOwnMessage() throws Exception {
        var scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition definition) {
                return definition.getMetadata().isIndependent();
            }
        };
        scanner.addIncludeFilter((reader, factory) -> true);

        List<String> constraints = new ArrayList<>();
        List<String> onDefaultMessage = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents("com.example.fitlink")) {
            Class<?> type = Class.forName(definition.getBeanClassName(), false, getClass().getClassLoader());
            for (Field field : type.getDeclaredFields()) {
                for (Annotation constraint : field.getAnnotations()) {
                    Class<? extends Annotation> kind = constraint.annotationType();
                    if (!kind.getPackageName().equals("jakarta.validation.constraints")) {
                        continue;
                    }
                    String where = type.getName() + "." + field.getName() + " @" + kind.getSimpleName();
                    constraints.add(where);
                    String message = (String) kind.getMethod("message").invoke(constraint);
                    if (message.startsWith("{jakarta.validation.constraints.")) {
                        onDefaultMessage.add(where);
                    }
                }
            }
        }

        assertThat(constraints)
                .as("the scan has to find the request constraints, or this test proves nothing")
                .hasSizeGreaterThanOrEqualTo(FLOOR);
        assertThat(onDefaultMessage)
                .as("constraints that would show a person a bare default message")
                .isEmpty();
    }
}
