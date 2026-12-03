package pl.zsz.urlshortener.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import pl.zsz.urlshortener.exception.RateLimitExceededException;

import java.time.Clock;

/**
 * NFR-4: limits link creation (POST /api/urls) per client IP. Registered for that path in {@link WebConfig}.
 * An interceptor runs inside Spring MVC, so the thrown exception reaches GlobalExceptionHandler
 * like any other error; a servlet filter would run before it and need its own error rendering.
 * <p>
 * Known limitations:
 * <ul>
 *   <li>Behind a reverse proxy {@code getRemoteAddr()} returns the proxy's IP, so all clients share one limit.
 *       The fix is {@code server.forward-headers-strategy} with a trusted proxy, never trusting the raw header.</li>
 *   <li>An IPv6 client usually owns a whole /64 range and can rotate addresses to get a fresh limit each time.</li>
 *   <li>The fixed window lets through up to 2x the limit around a window boundary (see {@link RateLimiter}).</li>
 * </ul>
 */
@Component
public class RateLimitInterceptor implements HandlerInterceptor {

	private final RateLimiter limiter;

	public RateLimitInterceptor(AppProperties properties, Clock clock) {
		AppProperties.RateLimit rateLimit = properties.rateLimit();
		this.limiter = new RateLimiter(rateLimit.requests(), rateLimit.window(), clock);
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (!HttpMethod.POST.matches(request.getMethod())) {
			return true;
		}
		// The TCP peer address, not X-Forwarded-For: that header is set by the client and trivial to fake.
		limiter.tryAcquire(request.getRemoteAddr()).ifPresent(retryAfter -> {
			throw new RateLimitExceededException(retryAfter);
		});
		return true;
	}

}
