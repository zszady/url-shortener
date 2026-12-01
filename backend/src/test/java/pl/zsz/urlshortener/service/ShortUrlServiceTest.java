package pl.zsz.urlshortener.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import pl.zsz.urlshortener.config.AppProperties;
import pl.zsz.urlshortener.dto.ShortUrlResponse;
import pl.zsz.urlshortener.exception.CodeGenerationException;
import pl.zsz.urlshortener.exception.InvalidUrlException;
import pl.zsz.urlshortener.model.ShortUrl;
import pl.zsz.urlshortener.repository.ShortUrlRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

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

}
