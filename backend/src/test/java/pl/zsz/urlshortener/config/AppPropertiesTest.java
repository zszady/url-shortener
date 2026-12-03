package pl.zsz.urlshortener.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class AppPropertiesTest {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withUserConfiguration(PropertiesConfig.class);

	@Test
	void shouldBindAllAppProperties() {
		contextRunner
				.withPropertyValues(
						"app.base-url=https://sho.rt",
						"app.code.length=9",
						"app.cors.allowed-origins=http://localhost:5173,http://localhost:3000")
				.run(context -> {
					AppProperties properties = context.getBean(AppProperties.class);
					assertThat(properties.baseUrl()).isEqualTo("https://sho.rt");
					assertThat(properties.code().length()).isEqualTo(9);
					assertThat(properties.cors().allowedOrigins())
							.containsExactly("http://localhost:5173", "http://localhost:3000");
				});
	}

	@Test
	void shouldDefaultCodeLengthToSevenWhenNotConfigured() {
		contextRunner
				.withPropertyValues("app.base-url=http://localhost:8080")
				.run(context -> {
					AppProperties properties = context.getBean(AppProperties.class);
					assertThat(properties.code().length()).isEqualTo(7);
					assertThat(properties.cors().allowedOrigins()).isEmpty();
				});
	}

	@Test
	void shouldBindReservedAliasesAndDefaultToEmptyList() {
		contextRunner
				.withPropertyValues("app.base-url=http://localhost:8080", "app.alias.reserved=api,Admin")
				.run(context -> assertThat(context.getBean(AppProperties.class).alias().reserved())
						.containsExactly("api", "Admin"));
		contextRunner
				.withPropertyValues("app.base-url=http://localhost:8080")
				.run(context -> assertThat(context.getBean(AppProperties.class).alias().reserved()).isEmpty());
	}

	@Test
	void shouldFailStartupWhenCodeLengthIsOutOfRange() {
		contextRunner
				.withPropertyValues("app.base-url=http://localhost:8080", "app.code.length=31")
				.run(context -> assertThat(context).hasFailed()
						.getFailure().rootCause()
						.isInstanceOf(BindValidationException.class)
						.hasMessageContaining("length"));
	}

	@Test
	void shouldFailStartupWhenBaseUrlIsMissing() {
		contextRunner
				.run(context -> assertThat(context).hasFailed()
						.getFailure().rootCause()
						.isInstanceOf(BindValidationException.class)
						.hasMessageContaining("baseUrl"));
	}

	@Test
	void shouldBindRateLimitAndDefaultToThirtyPerMinute() {
		contextRunner
				.withPropertyValues("app.base-url=http://localhost:8080",
						"app.rate-limit.requests=5", "app.rate-limit.window=30s")
				.run(context -> assertThat(context.getBean(AppProperties.class).rateLimit())
						.isEqualTo(new AppProperties.RateLimit(5, Duration.ofSeconds(30))));
		contextRunner
				.withPropertyValues("app.base-url=http://localhost:8080")
				.run(context -> assertThat(context.getBean(AppProperties.class).rateLimit())
						.isEqualTo(new AppProperties.RateLimit(30, Duration.ofMinutes(1))));
	}

	@Test
	void shouldFailStartupWhenRateLimitIsNotPositive() {
		contextRunner
				.withPropertyValues("app.base-url=http://localhost:8080", "app.rate-limit.requests=0")
				.run(context -> assertThat(context).hasFailed()
						.getFailure().rootCause()
						.isInstanceOf(BindValidationException.class)
						.hasMessageContaining("requests"));
		contextRunner
				.withPropertyValues("app.base-url=http://localhost:8080", "app.rate-limit.window=0s")
				.run(context -> assertThat(context).hasFailed()
						.getFailure().rootCause()
						.isInstanceOf(BindValidationException.class)
						.hasMessageContaining("window"));
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(AppProperties.class)
	static class PropertiesConfig {
	}

}
