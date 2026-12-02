package pl.zsz.urlshortener.dto;

import pl.zsz.urlshortener.model.ShortUrl;

import java.time.Instant;

public record ShortUrlResponse(String code, String shortUrl, String originalUrl, Instant createdAt, Instant expiresAt) {

	public static ShortUrlResponse from(ShortUrl entity, String baseUrl) {
		return new ShortUrlResponse(entity.getCode(), shortUrlFor(entity.getCode(), baseUrl),
				entity.getOriginalUrl(), entity.getCreatedAt(), entity.getExpiresAt());
	}

	static String shortUrlFor(String code, String baseUrl) {
		String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
		return base + "/" + code;
	}

}
