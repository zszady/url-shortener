package pl.zsz.urlshortener.config;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterTest {

	private static final Duration MINUTE = Duration.ofMinutes(1);

	private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T12:00:00Z"));

	@Test
	void shouldRejectThirtyFirstCallWithinOneMinute() {
		RateLimiter limiter = new RateLimiter(30, MINUTE, clock);

		for (int i = 0; i < 30; i++) {
			assertThat(limiter.tryAcquire("203.0.113.1")).as("call %d", i + 1).isEmpty();
		}

		assertThat(limiter.tryAcquire("203.0.113.1")).contains(MINUTE);
	}

	@Test
	void shouldReturnTimeLeftUntilWindowEnds() {
		RateLimiter limiter = new RateLimiter(1, MINUTE, clock);
		limiter.tryAcquire("203.0.113.1");

		clock.advance(Duration.ofSeconds(45));

		assertThat(limiter.tryAcquire("203.0.113.1")).contains(Duration.ofSeconds(15));
	}

	@Test
	void shouldAllowCallsAgainAfterWindowHasElapsed() {
		RateLimiter limiter = new RateLimiter(2, MINUTE, clock);
		limiter.tryAcquire("203.0.113.1");
		limiter.tryAcquire("203.0.113.1");
		assertThat(limiter.tryAcquire("203.0.113.1")).isPresent();

		clock.advance(MINUTE);

		assertThat(limiter.tryAcquire("203.0.113.1")).isEmpty();
		assertThat(limiter.tryAcquire("203.0.113.1")).isEmpty();
		assertThat(limiter.tryAcquire("203.0.113.1")).isPresent();
	}

	@Test
	void shouldCountEachKeySeparately() {
		RateLimiter limiter = new RateLimiter(1, MINUTE, clock);

		assertThat(limiter.tryAcquire("203.0.113.1")).isEmpty();
		assertThat(limiter.tryAcquire("203.0.113.1")).isPresent();

		assertThat(limiter.tryAcquire("198.51.100.2")).isEmpty();
	}

	@Test
	void shouldEvictWindowsThatHaveEnded() {
		RateLimiter limiter = new RateLimiter(5, MINUTE, clock);
		limiter.tryAcquire("203.0.113.1");
		limiter.tryAcquire("203.0.113.2");
		assertThat(limiter.trackedKeys()).isEqualTo(2);

		clock.advance(MINUTE);
		limiter.tryAcquire("198.51.100.3");

		assertThat(limiter.trackedKeys()).isEqualTo(1);
	}

	@Test
	void shouldAllowExactlyLimitCallsUnderConcurrency() throws Exception {
		int limit = 50;
		int threads = 200;
		RateLimiter limiter = new RateLimiter(limit, MINUTE, clock);
		AtomicInteger allowed = new AtomicInteger();
		CountDownLatch start = new CountDownLatch(1);
		CountDownLatch done = new CountDownLatch(threads);

		try (ExecutorService executor = Executors.newFixedThreadPool(16)) {
			for (int i = 0; i < threads; i++) {
				executor.submit(() -> {
					try {
						start.await();
						if (limiter.tryAcquire("203.0.113.1").isEmpty()) {
							allowed.incrementAndGet();
						}
					} catch (InterruptedException e) {
						Thread.currentThread().interrupt();
					} finally {
						done.countDown();
					}
				});
			}
			start.countDown();
			assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
		}

		assertThat(allowed.get()).isEqualTo(limit);
	}

	private static final class MutableClock extends Clock {

		private volatile Instant now;

		MutableClock(Instant now) {
			this.now = now;
		}

		void advance(Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public Instant instant() {
			return now;
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			throw new UnsupportedOperationException();
		}

	}

}
