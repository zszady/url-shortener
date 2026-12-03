package pl.zsz.urlshortener.config;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Fixed window rate limiter kept in memory: each key (client IP) may make {@code limit} calls per {@code window}.
 * The window of a key starts with its first call and resets once it has fully elapsed.
 * Trade-off of fixed windows: calls at the end of one window and the start of the next can add up to 2x the limit
 * within a short time. State lives in this JVM only, so it is per instance and lost on restart.
 */
public class RateLimiter {

	private final int limit;
	private final Duration window;
	private final Clock clock;
	private final ConcurrentMap<String, Window> windows = new ConcurrentHashMap<>();
	private final AtomicReference<Instant> nextEviction;

	public RateLimiter(int limit, Duration window, Clock clock) {
		this.limit = limit;
		this.window = window;
		this.clock = clock;
		this.nextEviction = new AtomicReference<>(clock.instant().plus(window));
	}

	/**
	 * Counts one call for the key.
	 *
	 * @return empty when the call is allowed, otherwise the time left until the current window ends
	 */
	public Optional<Duration> tryAcquire(String key) {
		Instant now = clock.instant();
		evictExpiredWindows(now);
		// compute() runs atomically per key, so concurrent requests from one IP cannot lose an increment.
		Window current = windows.compute(key, (k, existing) -> existing == null || existing.hasEnded(now, window)
				? new Window(now, 1)
				// Capped at limit + 1: the count only has to tell "over the limit", and it never overflows.
				: new Window(existing.start(), Math.min(existing.count() + 1, limit + 1)));
		if (current.count() <= limit) {
			return Optional.empty();
		}
		return Optional.of(Duration.between(now, current.start().plus(window)));
	}

	int trackedKeys() {
		return windows.size();
	}

	// Without eviction every IP ever seen would stay in memory. One pass per window keeps the cost low.
	private void evictExpiredWindows(Instant now) {
		Instant due = nextEviction.get();
		if (now.isBefore(due) || !nextEviction.compareAndSet(due, now.plus(window))) {
			return;
		}
		// removeIf on a ConcurrentHashMap view removes an entry only if it still holds the tested value,
		// so a window that another thread has just renewed is not lost.
		windows.values().removeIf(w -> w.hasEnded(now, window));
	}

	private record Window(Instant start, int count) {

		boolean hasEnded(Instant now, Duration length) {
			return !now.isBefore(start.plus(length));
		}

	}

}
