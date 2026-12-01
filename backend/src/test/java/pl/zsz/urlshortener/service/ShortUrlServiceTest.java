package pl.zsz.urlshortener.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import pl.zsz.urlshortener.config.AppProperties;
import pl.zsz.urlshortener.dto.ShortUrlDetailsResponse;
import pl.zsz.urlshortener.dto.ShortUrlResponse;
import pl.zsz.urlshortener.exception.CodeGenerationException;
import pl.zsz.urlshortener.exception.InvalidUrlException;
import pl.zsz.urlshortener.exception.ShortUrlNotFoundException;
import pl.zsz.urlshortener.model.ShortUrl;
import pl.zsz.urlshortener.repository.ShortUrlRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShortUrlServiceTest {

	private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");

	@Mock
	private ShortUrlRepository repository;

	@Mock
	private CodeGenerator codeGenerator;

	private ShortUrlService service;

	@BeforeEach
	void setUp() {
		AppProperties properties = new AppProperties("https://sho.rt/",
				new AppProperties.Code(7), new AppProperties.Cors(List.of()));
		service = new ShortUrlService(repository, codeGenerator, new UrlPolicy(properties), properties,
				Clock.fixed(NOW, ZoneOffset.UTC));
	}

	@Test
	void shouldCreateShortUrlOnFirstAttempt() {
		when(codeGenerator.generate()).thenReturn("abc1234");
		when(repository.saveAndFlush(any(ShortUrl.class))).thenAnswer(inv -> inv.getArgument(0));

		ShortUrlResponse response = service.create("https://example.com/path");

		assertThat(response.code()).isEqualTo("abc1234");
		assertThat(response.shortUrl()).isEqualTo("https://sho.rt/abc1234");
		assertThat(response.originalUrl()).isEqualTo("https://example.com/path");
		assertThat(response.createdAt()).isEqualTo(NOW);
	}

	@Test
	void shouldRetryWhenCodeAlreadyExists() {
		when(codeGenerator.generate()).thenReturn("taken01", "free001");
		when(repository.existsByCode("taken01")).thenReturn(true);
		when(repository.saveAndFlush(any(ShortUrl.class))).thenAnswer(inv -> inv.getArgument(0));

		ShortUrlResponse response = service.create("https://example.com");

		assertThat(response.code()).isEqualTo("free001");
		verify(repository, times(1)).saveAndFlush(any(ShortUrl.class));
	}

	@Test
	void shouldRetryWhenInsertHitsUniqueConstraint() {
		when(codeGenerator.generate()).thenReturn("race001", "free001");
		when(repository.saveAndFlush(any(ShortUrl.class)))
				.thenThrow(new DataIntegrityViolationException("duplicate key"))
				.thenAnswer(inv -> inv.getArgument(0));

		ShortUrlResponse response = service.create("https://example.com");

		assertThat(response.code()).isEqualTo("free001");
		verify(repository, times(2)).saveAndFlush(any(ShortUrl.class));
	}

	@Test
	void shouldThrowAfterFiveCollisions() {
		when(codeGenerator.generate()).thenReturn("taken01");
		when(repository.existsByCode("taken01")).thenReturn(true);

		assertThatThrownBy(() -> service.create("https://example.com"))
				.isInstanceOf(CodeGenerationException.class);
		verify(codeGenerator, times(ShortUrlService.MAX_ATTEMPTS)).generate();
		verify(repository, never()).saveAndFlush(any(ShortUrl.class));
	}

	@Test
	void shouldRejectUrlPointingToThisService() {
		assertThatThrownBy(() -> service.create("https://SHO.RT/abc1234"))
				.isInstanceOf(InvalidUrlException.class)
				.hasMessage("The URL must not point to this service");
		verify(repository, never()).existsByCode(anyString());
	}

	@Test
	void shouldResolveRedirectAndIncrementClickCount() {
		when(repository.findByCode("abc1234")).thenReturn(Optional.of(
				ShortUrl.create("abc1234", "https://example.com", Clock.fixed(NOW, ZoneOffset.UTC))));
		when(repository.incrementClickCount("abc1234")).thenReturn(1);

		assertThat(service.resolveForRedirect("abc1234")).isEqualTo("https://example.com");
		verify(repository).incrementClickCount("abc1234");
	}

	@Test
	void shouldThrowNotFoundWhenRedirectCodeDoesNotExist() {
		when(repository.findByCode("missing")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.resolveForRedirect("missing"))
				.isInstanceOf(ShortUrlNotFoundException.class)
				.hasMessage("Short URL with code 'missing' not found");
		verify(repository, never()).incrementClickCount(anyString());
	}

	@Test
	void shouldThrowNotFoundWhenRowDisappearsBeforeIncrement() {
		when(repository.findByCode("gone123")).thenReturn(Optional.of(
				ShortUrl.create("gone123", "https://example.com", Clock.fixed(NOW, ZoneOffset.UTC))));
		when(repository.incrementClickCount("gone123")).thenReturn(0);

		assertThatThrownBy(() -> service.resolveForRedirect("gone123"))
				.isInstanceOf(ShortUrlNotFoundException.class);
	}

	@Test
	void shouldReturnOriginalUrlWithoutIncrementing() {
		when(repository.findByCode("abc1234")).thenReturn(Optional.of(
				ShortUrl.create("abc1234", "https://example.com", Clock.fixed(NOW, ZoneOffset.UTC))));

		assertThat(service.getOriginalUrl("abc1234")).isEqualTo("https://example.com");
		verify(repository, never()).incrementClickCount(anyString());
	}

	@Test
	void shouldTruncateCreatedAtToMicroseconds() {
		Instant withNanos = Instant.parse("2026-11-30T12:00:00.123456789Z");
		ShortUrl shortUrl = ShortUrl.create("abc1234", "https://example.com", Clock.fixed(withNanos, ZoneOffset.UTC));

		assertThat(shortUrl.getCreatedAt()).isEqualTo(Instant.parse("2026-11-30T12:00:00.123456Z"));
	}

	@Test
	void shouldReturnDetailsWithoutIncrementingClickCount() {
		Clock fixed = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC);
		when(repository.findByCode("abc1234"))
				.thenReturn(Optional.of(ShortUrl.create("abc1234", "https://example.com", fixed)));

		ShortUrlDetailsResponse details = service.getDetails("abc1234");

		assertThat(details).isEqualTo(new ShortUrlDetailsResponse("abc1234", "https://sho.rt/abc1234",
				"https://example.com", Instant.parse("2026-11-30T12:00:00Z"), 0, null));
		verify(repository, never()).incrementClickCount(anyString());
	}

	@Test
	void shouldThrowNotFoundForUnknownCodeInDetails() {
		when(repository.findByCode("nope999")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.getDetails("nope999")).isInstanceOf(ShortUrlNotFoundException.class);
	}

}
