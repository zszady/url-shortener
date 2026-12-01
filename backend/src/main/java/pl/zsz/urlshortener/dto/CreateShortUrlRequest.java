package pl.zsz.urlshortener.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import pl.zsz.urlshortener.dto.validation.ValidUrl;

public record CreateShortUrlRequest(
		@NotBlank(message = "URL must not be blank")
		@Size(max = 2048, message = "URL must be at most 2048 characters long")
		@ValidUrl
		String url) {

	public CreateShortUrlRequest {
		// Trim once here so validation, UrlPolicy and the database all see the same value.
		url = url == null ? null : url.trim();
	}

}
