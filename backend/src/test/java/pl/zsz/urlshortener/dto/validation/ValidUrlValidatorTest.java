package pl.zsz.urlshortener.dto.validation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ValidUrlValidatorTest {

	private final ValidUrlValidator validator = new ValidUrlValidator();

	@ParameterizedTest
	@ValueSource(strings = {
			"javascript:alert(1)",
			"data:text/html,<h1>hi</h1>",
			"file:///etc/passwd",
			"ftp://x",
			"example.com",
			"http://",
			"https://",
			"http:///path",
			"http://exa mple.com",
			"",
			"   ",
			"mailto:a@b.com",
			"http://exa	mple.com",
			// Known limitation: java.net.URI has no host for IDN or "_" names; IDN must be sent as punycode.
			"https://żółw.pl",
			"https://my_host.example.com"
	})
	void shouldRejectInvalidUrls(String url) {
		assertThat(validator.isValid(url, null)).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"http://example.com",
			"https://example.com",
			"https://example.com/path?q=1&b=2#section",
			"HTTPS://EXAMPLE.COM",
			"Http://example.com:8080/x",
			"  https://example.com  ",
			"http://localhost:3000",
			"http://[::1]:8080/",
			"https://xn--w-uga1v8h.pl"
	})
	void shouldAcceptValidUrls(String url) {
		assertThat(validator.isValid(url, null)).isTrue();
	}

	@Test
	void shouldAcceptUrlOfExactlyMaxLength() {
		assertThat(validator.isValid(urlOfLength(ValidUrlValidator.MAX_LENGTH), null)).isTrue();
	}

	@Test
	void shouldRejectUrlLongerThanMaxLength() {
		assertThat(validator.isValid(urlOfLength(ValidUrlValidator.MAX_LENGTH + 1), null)).isFalse();
	}

	@Test
	void shouldTreatNullAsValidSoThatNotBlankReportsIt() {
		assertThat(validator.isValid(null, null)).isTrue();
	}

	private static String urlOfLength(int length) {
		String prefix = "https://example.com/";
		return prefix + "a".repeat(length - prefix.length());
	}

}
