package pl.zsz.urlshortener.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import pl.zsz.urlshortener.dto.validation.ValidUrl;

import java.time.Instant;

public record CreateShortUrlRequest(
		@NotBlank(message = "URL must not be blank")
		@Size(max = 2048, message = "URL must be at most 2048 characters long")
		@ValidUrl
		String url,

		// Same character set and length as the redirect route in RedirectController.
		@Pattern(regexp = "[a-zA-Z0-9_-]{3,30}",
				message = "Alias must be 3-30 characters long and contain only letters, digits, '-' or '_'")
		String alias,

		// Fast feedback for clients; ShortUrlService re-checks against the injected Clock (single source of "now").
		@Future(message = "Expiration date must be in the future")
		Instant expiresAt) {

	public CreateShortUrlRequest {
		// Trim once here so validation, UrlPolicy and the database all see the same value.
		url = url == null ? null : url.trim();
		// An empty form field means "no alias", so a blank value falls back to a generated code.
		alias = alias == null || alias.isBlank() ? null : alias.trim();
	}

}
