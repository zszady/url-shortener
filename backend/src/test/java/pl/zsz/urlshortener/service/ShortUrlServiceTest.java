package pl.zsz.urlshortener.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import pl.zsz.urlshortener.config.AppProperties;
import pl.zsz.urlshortener.dto.ShortUrlDetailsResponse;
import pl.zsz.urlshortener.dto.ShortUrlResponse;
import pl.zsz.urlshortener.exception.AliasAlreadyExistsException;
import pl.zsz.urlshortener.exception.CodeGenerationException;
import pl.zsz.urlshortener.exception.InvalidExpirationException;
import pl.zsz.urlshortener.exception.InvalidUrlException;
import pl.zsz.urlshortener.exception.ReservedAliasException;
import pl.zsz.urlshortener.exception.ShortUrlExpiredException;
import pl.zsz.urlshortener.exception.ShortUrlNotFoundException;
import pl.zsz.urlshortener.model.ShortUrl;
import pl.zsz.urlshortener.repository.ShortUrlRepository;

import java.time.Clock;
import java.time.Duration;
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
import static org.mockito.Mockito.verifyNoInteractions;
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
				new AppProperties.Code(7), new AppProperties.Cors(List.of()),
				new AppProperties.Alias(List.of("api", "Admin")),
				new AppProperties.RateLimit(30, Duration.ofMinutes(1)));
		service = new ShortUrlService(repository, codeGenerator, new UrlPolicy(properties), properties,
				Clock.fixed(NOW, ZoneOffset.UTC));
	}

	@Test
	void shouldCreateShortUrlOnFirstAttempt() {
		when(codeGenerator.generate()).thenReturn("abc1234");
		when(repository.saveAndFlush(any(ShortUrl.class))).thenAnswer(inv -> inv.getArgument(0));

		ShortUrlResponse response = service.create("https://example.com/path", null, null);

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

		ShortUrlResponse response = service.create("https://example.com", null, null);

		assertThat(response.code()).isEqualTo("free001");
		verify(repository, times(1)).saveAndFlush(any(ShortUrl.class));
	}

	@Test
	void shouldRetryWhenInsertHitsUniqueConstraint() {
		when(codeGenerator.generate()).thenReturn("race001", "free001");
		when(repository.saveAndFlush(any(ShortUrl.class)))
				.thenThrow(new DataIntegrityViolationException("duplicate key"))
				.thenAnswer(inv -> inv.getArgument(0));

		ShortUrlResponse response = service.create("https://example.com", null, null);

		assertThat(response.code()).isEqualTo("free001");
		verify(repository, times(2)).saveAndFlush(any(ShortUrl.class));
	}

	@Test
	void shouldThrowAfterFiveCollisions() {
		when(codeGenerator.generate()).thenReturn("taken01");
		when(repository.existsByCode("taken01")).thenReturn(true);

		assertThatThrownBy(() -> service.create("https://example.com", null, null))
				.isInstanceOf(CodeGenerationException.class);
		verify(codeGenerator, times(ShortUrlService.MAX_ATTEMPTS)).generate();
		verify(repository, never()).saveAndFlush(any(ShortUrl.class));
	}

	@Test
	void shouldRejectUrlPointingToThisService() {
		assertThatThrownBy(() -> service.create("https://SHO.RT/abc1234", null, null))
				.isInstanceOf(InvalidUrlException.class)
				.hasMessage("The URL must not point to this service");
		verify(repository, never()).existsByCode(anyString());
	}

	@Test
	void shouldCreateShortUrlWithAliasWithoutGeneratingCode() {
		when(repository.saveAndFlush(any(ShortUrl.class))).thenAnswer(inv -> inv.getArgument(0));

		ShortUrlResponse response = service.create("https://example.com", "my-link_1", null);

		assertThat(response.code()).isEqualTo("my-link_1");
		assertThat(response.shortUrl()).isEqualTo("https://sho.rt/my-link_1");
		verifyNoInteractions(codeGenerator);
	}

	@ParameterizedTest
	@ValueSource(strings = {"api", "API", "Api", "admin", "ADMIN"})
	void shouldRejectReservedAliasCaseInsensitively(String alias) {
		assertThatThrownBy(() -> service.create("https://example.com", alias, null))
				.isInstanceOf(ReservedAliasException.class);
		verify(repository, never()).existsByCode(anyString());
		verify(repository, never()).saveAndFlush(any(ShortUrl.class));
	}

	@Test
	void shouldAcceptAliasThatOnlyContainsReservedWord() {
		when(repository.saveAndFlush(any(ShortUrl.class))).thenAnswer(inv -> inv.getArgument(0));

		assertThat(service.create("https://example.com", "api-docs", null).code()).isEqualTo("api-docs");
	}

	@Test
	void shouldThrowConflictWhenAliasAlreadyExists() {
		when(repository.existsByCode("taken")).thenReturn(true);

		assertThatThrownBy(() -> service.create("https://example.com", "taken", null))
				.isInstanceOf(AliasAlreadyExistsException.class)
				.hasMessage("Alias 'taken' is already taken");
		verify(repository, never()).saveAndFlush(any(ShortUrl.class));
	}

	@Test
	void shouldThrowConflictWithoutRetryWhenAliasIsTakenConcurrently() {
		// Free before the INSERT, taken after it: another request won the race.
		when(repository.existsByCode("race")).thenReturn(false, true);
		when(repository.saveAndFlush(any(ShortUrl.class)))
				.thenThrow(new DataIntegrityViolationException("duplicate key"));

		assertThatThrownBy(() -> service.create("https://example.com", "race", null))
				.isInstanceOf(AliasAlreadyExistsException.class);
		verify(repository, times(1)).saveAndFlush(any(ShortUrl.class));
		verifyNoInteractions(codeGenerator);
	}

	@Test
	void shouldRethrowIntegrityViolationNotCausedByTakenAlias() {
		DataIntegrityViolationException otherViolation = new DataIntegrityViolationException("check constraint");
		when(repository.existsByCode("broken")).thenReturn(false, false);
		when(repository.saveAndFlush(any(ShortUrl.class))).thenThrow(otherViolation);

		assertThatThrownBy(() -> service.create("https://example.com", "broken", null)).isSameAs(otherViolation);
	}

	@Test
	void shouldCheckUrlPolicyBeforeAlias() {
		assertThatThrownBy(() -> service.create("https://sho.rt/abc1234", "api", null))
				.isInstanceOf(InvalidUrlException.class);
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

	@Test
	void shouldStoreAndReturnExpiresAt() {
		Instant expiresAt = NOW.plusSeconds(3600);
		when(codeGenerator.generate()).thenReturn("abc1234");
		when(repository.saveAndFlush(any(ShortUrl.class))).thenAnswer(inv -> inv.getArgument(0));

		ShortUrlResponse response = service.create("https://example.com", null, expiresAt);

		assertThat(response.expiresAt()).isEqualTo(expiresAt);
	}

	@Test
	void shouldStoreExpiresAtForAlias() {
		Instant expiresAt = NOW.plusSeconds(60);
		when(repository.saveAndFlush(any(ShortUrl.class))).thenAnswer(inv -> inv.getArgument(0));

		assertThat(service.create("https://example.com", "my-link", expiresAt).expiresAt()).isEqualTo(expiresAt);
	}

	@ParameterizedTest
	@ValueSource(strings = {"2026-11-30T12:00:00Z", "2026-11-30T11:59:59.999999Z", "2000-01-01T00:00:00Z",
			"+10000-01-01T00:00:00Z"})
	void shouldRejectExpiresAtNotInTheFutureOrTooFar(String expiresAt) {
		assertThatThrownBy(() -> service.create("https://example.com", null, Instant.parse(expiresAt)))
				.isInstanceOf(InvalidExpirationException.class);
		verifyNoInteractions(codeGenerator);
		verify(repository, never()).saveAndFlush(any());
	}

	@Test
	void shouldRejectExpiresAtThatIsNotInTheFutureAfterTruncationToMicroseconds() {
		assertThatThrownBy(() -> service.create("https://example.com", null, NOW.plusNanos(500)))
				.isInstanceOf(InvalidExpirationException.class);
		verify(repository, never()).saveAndFlush(any());
	}

	@Test
	void shouldAcceptMaxExpiresAt() {
		when(repository.saveAndFlush(any(ShortUrl.class))).thenAnswer(inv -> inv.getArgument(0));

		assertThat(service.create("https://example.com", "far-away", ShortUrlService.MAX_EXPIRES_AT).expiresAt())
				.isEqualTo(ShortUrlService.MAX_EXPIRES_AT);
	}

	@Test
	void shouldRedirectOneMicrosecondBeforeExpiry() {
		when(repository.findByCode("abc1234")).thenReturn(Optional.of(expiringAt(NOW.plusNanos(1_000))));
		when(repository.incrementClickCount("abc1234")).thenReturn(1);

		assertThat(service.resolveForRedirect("abc1234")).isEqualTo("https://example.com");
	}

	@ParameterizedTest
	@ValueSource(longs = {0, 1, 86_400})
	void shouldThrowExpiredWithoutIncrementingAtOrAfterExpiry(long secondsAfterExpiry) {
		when(repository.findByCode("abc1234")).thenReturn(Optional.of(expiringAt(NOW.minusSeconds(secondsAfterExpiry))));

		assertThatThrownBy(() -> service.resolveForRedirect("abc1234")).isInstanceOf(ShortUrlExpiredException.class);
		verify(repository, never()).incrementClickCount(anyString());
	}

	@Test
	void shouldThrowExpiredOnHeadLookup() {
		when(repository.findByCode("abc1234")).thenReturn(Optional.of(expiringAt(NOW)));

		assertThatThrownBy(() -> service.getOriginalUrl("abc1234")).isInstanceOf(ShortUrlExpiredException.class);
	}

	@Test
	void shouldReturnDetailsOfExpiredLink() {
		when(repository.findByCode("abc1234")).thenReturn(Optional.of(expiringAt(NOW.minusSeconds(60))));

		assertThat(service.getDetails("abc1234").expiresAt()).isEqualTo(NOW.minusSeconds(60));
	}

	// Created two days before NOW, so an expiry in the recent past was valid at creation time.
	private static ShortUrl expiringAt(Instant expiresAt) {
		return ShortUrl.create("abc1234", "https://example.com", expiresAt,
				Clock.fixed(NOW.minusSeconds(3600 * 24 * 2), ZoneOffset.UTC));
	}

}
