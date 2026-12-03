package pl.zsz.urlshortener.exception;

import java.time.Duration;

public class RateLimitExceededException extends RuntimeException {

	private final Duration retryAfter;

	public RateLimitExceededException(Duration retryAfter) {
		super("Rate limit exceeded, retry after " + retryAfter);
		this.retryAfter = retryAfter;
	}

	public Duration getRetryAfter() {
		return retryAfter;
	}

}
