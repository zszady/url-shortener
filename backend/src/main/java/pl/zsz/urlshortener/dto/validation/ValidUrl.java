package pl.zsz.urlshortener.dto.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The annotated string must be an absolute http/https URL with a non-empty host and at most
 * {@value ValidUrlValidator#MAX_LENGTH} characters. {@code null} is considered valid (combine with {@code @NotBlank}).
 */
@Documented
@Constraint(validatedBy = ValidUrlValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidUrl {

	String message() default "The provided URL is invalid";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

}
