package pl.zsz.urlshortener.dto;

import pl.zsz.urlshortener.model.ShortUrl;

import java.time.Instant;

public record ShortUrlDetailsResponse(String code, String shortUrl, String originalUrl, Instant createdAt,
		long clickCount, Instant expiresAt) {

	public static ShortUrlDetailsResponse from(ShortUrl entity, String baseUrl) {
		return new ShortUrlDetailsResponse(entity.getCode(), ShortUrlResponse.shortUrlFor(entity.getCode(), baseUrl),
				entity.getOriginalUrl(), entity.getCreatedAt(), entity.getClickCount(), entity.getExpiresAt());
	}

}
