package pl.zsz.urlshortener.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

/**
 * Application settings bound from the {@code app.*} keys in application.yml.
 * Invalid values stop the application at startup instead of failing later at runtime.
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
		@NotBlank String baseUrl,
		@Valid @NotNull @DefaultValue Code code,
		@Valid @NotNull @DefaultValue Cors cors,
		@Valid @NotNull @DefaultValue Alias alias,
		@Valid @NotNull @DefaultValue RateLimit rateLimit) {

	public record Code(
			// Upper bound: short_url.code is VARCHAR(30) and the redirect route accepts at most 30 characters.
			@Min(3) @Max(30) @DefaultValue("7") int length) {
	}

	public record Cors(@NotNull @DefaultValue List<String> allowedOrigins) {
	}

	/**
	 * @param reserved aliases that users may not claim; compared case-insensitively
	 */
	public record Alias(@NotNull @DefaultValue List<String> reserved) {
	}

	/**
	 * NFR-4: at most {@code requests} link creations per client IP within one {@code window}.
	 */
	public record RateLimit(
			@Min(1) @DefaultValue("30") int requests,
			@NotNull @DurationMin(seconds = 1) @DefaultValue("1m") Duration window) {
	}

}
