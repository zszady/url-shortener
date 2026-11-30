package pl.zsz.urlshortener.repository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import pl.zsz.urlshortener.TestcontainersConfiguration;
import pl.zsz.urlshortener.model.ShortUrl;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs without the test transaction: every thread needs its own committed transaction,
 * otherwise the threads would not see the row and the test would prove nothing.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ShortUrlRepositoryConcurrencyTest {

	private static final int THREADS = 8;
	private static final int CLICKS = 50;

	@Autowired
	private ShortUrlRepository repository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@BeforeEach
	@AfterEach
	void cleanUp() {
		repository.deleteAllInBatch();
	}

	@Test
	void shouldNotLoseClicksWhenIncrementedConcurrently() throws Exception {
		// given
		repository.saveAndFlush(ShortUrl.create("conc001", "https://example.com", Clock.systemUTC()));
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(THREADS);

		// when
		List<Future<Integer>> results = new ArrayList<>();
		try {
			for (int i = 0; i < CLICKS; i++) {
				results.add(executor.submit(() -> {
					start.await();
					return tx.execute(status -> repository.incrementClickCount("conc001"));
				}));
			}
			start.countDown();
			for (Future<Integer> result : results) {
				assertThat(result.get(30, TimeUnit.SECONDS)).isEqualTo(1);
			}
		}
		finally {
			executor.shutdownNow();
		}

		// then
		assertThat(repository.findByCode("conc001"))
				.hasValueSatisfying(url -> assertThat(url.getClickCount()).isEqualTo(CLICKS));
	}

}
