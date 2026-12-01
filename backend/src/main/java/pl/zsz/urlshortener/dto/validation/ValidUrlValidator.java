package pl.zsz.urlshortener.dto.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;

public class ValidUrlValidator implements ConstraintValidator<ValidUrl, String> {

	public static final int MAX_LENGTH = 2048;

	private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");

	@Override
	public boolean isValid(String value, ConstraintValidatorContext context) {
		if (value == null) {
			return true;
		}
		String url = value.trim();
		if (url.isEmpty() || url.length() > MAX_LENGTH) {
			return false;
		}
		try {
			URI uri = new URI(url);
			String scheme = uri.getScheme();
			// getHost() is null for opaque URIs (javascript:, data:) and for authorities that are not a valid host.
			String host = uri.getHost();
			return scheme != null
					&& ALLOWED_SCHEMES.contains(scheme.toLowerCase(Locale.ROOT))
					&& host != null
					&& !host.isBlank();
		} catch (URISyntaxException e) {
			return false;
		}
	}

}
