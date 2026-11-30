package pl.zsz.urlshortener.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import pl.zsz.urlshortener.TestcontainersConfiguration;
import pl.zsz.urlshortener.model.ShortUrl;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@Import(TestcontainersConfiguration.class)
class ShortUrlRepositoryTest {

	private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
	private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

	@Autowired
	private ShortUrlRepository repository;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void shouldSaveAndFindByCode() {
		// given
		ShortUrl saved = repository.saveAndFlush(ShortUrl.create("abc1234", "https://example.com/page?q=1", CLOCK));
		entityManager.clear();

		// when
		Optional<ShortUrl> found = repository.findByCode("abc1234");

		// then
		assertThat(saved.getId()).isNotNull();
		assertThat(found).hasValueSatisfying(url -> {
			assertThat(url.getId()).isEqualTo(saved.getId());
			assertThat(url.getCode()).isEqualTo("abc1234");
			assertThat(url.getOriginalUrl()).isEqualTo("https://example.com/page?q=1");
			assertThat(url.getCreatedAt()).isEqualTo(NOW);
			assertThat(url.getExpiresAt()).isNull();
			assertThat(url.getClickCount()).isZero();
		});
	}

	@Test
	void shouldReturnEmptyWhenCodeDoesNotExist() {
		assertThat(repository.findByCode("missing")).isEmpty();
	}

	@Test
	void shouldReportWhetherCodeExists() {
		// given
		repository.saveAndFlush(ShortUrl.create("exists1", "https://example.com", CLOCK));

		// when / then
		assertThat(repository.existsByCode("exists1")).isTrue();
		assertThat(repository.existsByCode("missing")).isFalse();
	}

	@Test
	void shouldRejectDuplicateCode() {
		// given
		repository.saveAndFlush(ShortUrl.create("dup1234", "https://example.com/a", CLOCK));

		// when / then: flush is needed, otherwise the INSERT never reaches the UNIQUE constraint
		assertThatThrownBy(() -> repository.saveAndFlush(ShortUrl.create("dup1234", "https://example.com/b", CLOCK)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void shouldIncrementClickCountByOne() {
		// given
		repository.saveAndFlush(ShortUrl.create("click01", "https://example.com", CLOCK));

		// when
		int updated = repository.incrementClickCount("click01");
		repository.incrementClickCount("click01");

		// then: clearAutomatically drops the stale entity, so this reads the value from the database
		assertThat(updated).isEqualTo(1);
		assertThat(repository.findByCode("click01")).hasValueSatisfying(url -> assertThat(url.getClickCount()).isEqualTo(2));
	}

	@Test
	void shouldReturnZeroWhenIncrementingMissingCode() {
		assertThat(repository.incrementClickCount("missing")).isZero();
	}

}
