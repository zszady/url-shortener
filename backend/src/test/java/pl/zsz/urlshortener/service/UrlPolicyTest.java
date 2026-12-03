package pl.zsz.urlshortener.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import pl.zsz.urlshortener.config.AppProperties;
import pl.zsz.urlshortener.exception.InvalidUrlException;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UrlPolicyTest {

	private final UrlPolicy policy = new UrlPolicy(properties("https://sho.rt"));

	@ParameterizedTest
	@ValueSource(strings = {
			"https://sho.rt/abc1234",
			"http://sho.rt",
			"HTTPS://SHO.RT/x",
			"https://sho.rt:8443/x?y=1",
			" https://sho.rt/abc ",
			"https://sho.rt./x",
			"https://SHO.RT./x",
			"https://evil@sho.rt/x"
	})
	void shouldRejectUrlPointingToOwnBaseUrl(String url) {
		assertThatThrownBy(() -> policy.check(url))
				.isInstanceOf(InvalidUrlException.class)
				.hasMessage("The URL must not point to this service");
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"https://example.com",
			"https://sub.sho.rt/x",
			"https://sho.rt.example.com/x",
			"https://example.com/?next=https://sho.rt",
			"https://sho.rt@evil.com/"
	})
	void shouldAcceptUrlPointingToOtherHost(String url) {
		assertThatCode(() -> policy.check(url)).doesNotThrowAnyException();
	}

	@Test
	void shouldUseHostFromConfiguredLocalBaseUrl() {
		UrlPolicy localPolicy = new UrlPolicy(properties("http://localhost:8080"));

		assertThatThrownBy(() -> localPolicy.check("http://localhost:8080/abc"))
				.isInstanceOf(InvalidUrlException.class);
		assertThatCode(() -> localPolicy.check("https://example.com")).doesNotThrowAnyException();
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"http://localhost:8080/abc",
			"http://LOCALHOST:8080/abc",
			"http://localhost.:8080/x",
			"http://127.0.0.1:8080/abc",
			"http://[::1]:8080/"
	})
	void shouldRejectLoopbackUrlWithSamePortAsLocalBaseUrl(String url) {
		UrlPolicy localPolicy = new UrlPolicy(properties("http://localhost:8080"));

		assertThatThrownBy(() -> localPolicy.check(url)).isInstanceOf(InvalidUrlException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"http://localhost:3000",
			"http://localhost:5173/",
			"http://127.0.0.1:9090/x",
			"http://localhost/x"
	})
	void shouldAcceptLoopbackUrlWithDifferentPortThanLocalBaseUrl(String url) {
		UrlPolicy localPolicy = new UrlPolicy(properties("http://localhost:8080"));

		assertThatCode(() -> localPolicy.check(url)).doesNotThrowAnyException();
	}

	@Test
	void shouldTreatMissingPortAsSchemeDefault() {
		UrlPolicy localPolicy = new UrlPolicy(properties("http://localhost:80"));

		assertThatThrownBy(() -> localPolicy.check("http://localhost/x")).isInstanceOf(InvalidUrlException.class);
		assertThatCode(() -> localPolicy.check("https://localhost/x")).doesNotThrowAnyException();
	}

	@Test
	void shouldNormalizeTrailingDotInConfiguredBaseUrl() {
		UrlPolicy dottedPolicy = new UrlPolicy(properties("https://sho.rt."));

		assertThatThrownBy(() -> dottedPolicy.check("https://sho.rt/x")).isInstanceOf(InvalidUrlException.class);
	}

	@ParameterizedTest
	@NullSource
	void shouldRejectNullUrl(String url) {
		assertThatThrownBy(() -> policy.check(url))
				.isInstanceOf(InvalidUrlException.class)
				.hasMessage("The provided URL is invalid");
	}

	@Test
	void shouldRejectUrlWithoutHost() {
		assertThatThrownBy(() -> policy.check("not a url"))
				.isInstanceOf(InvalidUrlException.class)
				.hasMessage("The provided URL is invalid");
	}

	@Test
	void shouldFailFastWhenBaseUrlHasNoHost() {
		assertThatThrownBy(() -> new UrlPolicy(properties("localhost")))
				.isInstanceOf(IllegalStateException.class);
	}

	private static AppProperties properties(String baseUrl) {
		return new AppProperties(baseUrl, new AppProperties.Code(7), new AppProperties.Cors(List.of()),
				new AppProperties.Alias(List.of()), new AppProperties.RateLimit(30, Duration.ofMinutes(1)));
	}

}
