package pl.zsz.urlshortener.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.zsz.urlshortener.config.AppProperties;
import pl.zsz.urlshortener.dto.ShortUrlDetailsResponse;
import pl.zsz.urlshortener.dto.ShortUrlResponse;
import pl.zsz.urlshortener.exception.AliasAlreadyExistsException;
import pl.zsz.urlshortener.exception.CodeGenerationException;
import pl.zsz.urlshortener.exception.InvalidExpirationException;
import pl.zsz.urlshortener.exception.ReservedAliasException;
import pl.zsz.urlshortener.exception.ShortUrlExpiredException;
import pl.zsz.urlshortener.exception.ShortUrlNotFoundException;
import pl.zsz.urlshortener.model.ShortUrl;
import pl.zsz.urlshortener.repository.ShortUrlRepository;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ShortUrlService {

	static final int MAX_ATTEMPTS = 5;

	// Keeps dates within 4-digit years: plain ISO-8601 for clients and far below PostgreSQL's timestamptz limit.
	static final Instant MAX_EXPIRES_AT = Instant.parse("9999-12-31T23:59:59Z");

	private static final Logger log = LoggerFactory.getLogger(ShortUrlService.class);

	private final ShortUrlRepository repository;
	private final CodeGenerator codeGenerator;
	private final UrlPolicy urlPolicy;
	private final AppProperties properties;
	private final Clock clock;
	private final Set<String> reservedAliases;

	public ShortUrlService(ShortUrlRepository repository, CodeGenerator codeGenerator, UrlPolicy urlPolicy,
			AppProperties properties, Clock clock) {
		this.repository = repository;
		this.codeGenerator = codeGenerator;
		this.urlPolicy = urlPolicy;
		this.properties = properties;
		this.clock = clock;
		this.reservedAliases = properties.alias().reserved().stream()
				.map(word -> word.toLowerCase(Locale.ROOT))
				.collect(Collectors.toUnmodifiableSet());
	}

	/**
	 * Creates a short URL with the given alias, or with a generated code when {@code alias} is null.
	 * {@code expiresAt} is optional; when set it must be in the future according to the injected {@link Clock}.
	 * <p>
	 * Intentionally not {@code @Transactional}: a failed saveAndFlush marks the surrounding transaction
	 * as rollback-only, so every attempt must run in its own (repository-level) transaction.
	 */
	public ShortUrlResponse create(String url, String alias, Instant requestedExpiresAt) {
		urlPolicy.check(url);
		// Validate the exact value PostgreSQL will store (microseconds), so a sub-microsecond future date cannot slip through.
		Instant expiresAt = requestedExpiresAt == null ? null : requestedExpiresAt.truncatedTo(ChronoUnit.MICROS);
		checkExpiresAt(expiresAt);
		// Safe after the policy check, which already parsed the same string with URI.create.
		String targetHost = URI.create(url).getHost();
		if (alias != null) {
			return createWithAlias(url, alias, expiresAt, targetHost);
		}
		for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
			String code = codeGenerator.generate();
			if (repository.existsByCode(code)) {
				continue;
			}
			try {
				return save(code, url, expiresAt, targetHost);
			} catch (DataIntegrityViolationException e) {
				// Another request inserted the same code between existsByCode and the INSERT.
				log.debug("Code collision on insert: code={}", code);
			}
		}
		log.error("Could not generate a unique code after {} attempts", MAX_ATTEMPTS);
		throw new CodeGenerationException("Could not generate a unique code after " + MAX_ATTEMPTS + " attempts");
	}

	private ShortUrlResponse createWithAlias(String url, String alias, Instant expiresAt, String targetHost) {
		// Case-insensitive, so "API" or "Admin" cannot be used to imitate a reserved path.
		if (reservedAliases.contains(alias.toLowerCase(Locale.ROOT))) {
			throw new ReservedAliasException(alias);
		}
		// Codes are case-sensitive (like generated base62 codes), so "MyLink" and "mylink" are different aliases.
		if (repository.existsByCode(alias)) {
			throw new AliasAlreadyExistsException(alias);
		}
		try {
			return save(alias, url, expiresAt, targetHost);
		} catch (DataIntegrityViolationException e) {
			// Only a row with this code proves a race on the UNIQUE constraint; any other violation is a real
			// error and must surface as 500 instead of being masked as "alias taken".
			if (!repository.existsByCode(alias)) {
				throw e;
			}
			// Unlike a generated code there is nothing to retry, the user has to pick another alias.
			throw new AliasAlreadyExistsException(alias);
		}
	}

	private void checkExpiresAt(Instant expiresAt) {
		if (expiresAt == null) {
			return;
		}
		if (!expiresAt.isAfter(Instant.now(clock))) {
			throw new InvalidExpirationException("Expiration date must be in the future");
		}
		if (expiresAt.isAfter(MAX_EXPIRES_AT)) {
			throw new InvalidExpirationException("Expiration date must not be later than 9999-12-31T23:59:59Z");
		}
	}

	private ShortUrlResponse save(String code, String url, Instant expiresAt, String targetHost) {
		ShortUrl saved = repository.saveAndFlush(ShortUrl.create(code, url, expiresAt, clock));
		// Key-value pairs become separate JSON fields in structured logs; the message keeps them readable locally.
		log.atInfo().addKeyValue("code", code).addKeyValue("targetHost", targetHost)
				.log("Short URL created: code={}, targetHost={}", code, targetHost);
		return ShortUrlResponse.from(saved, properties.baseUrl());
	}

	/**
	 * Returns the target URL and counts the click with an atomic UPDATE (no read-modify-write in Java).
	 * An expired link throws {@link ShortUrlExpiredException} before the counter is touched.
	 */
	@Transactional
	public String resolveForRedirect(String code) {
		String originalUrl = getOriginalUrl(code);
		if (repository.incrementClickCount(code) == 0) {
			// Deleted between the SELECT and the UPDATE.
			throw new ShortUrlNotFoundException(code);
		}
		log.debug("Redirect: code={}", code);
		return originalUrl;
	}

	/**
	 * Read-only lookup used by HEAD requests, which must not change the click counter.
	 * Throws {@link ShortUrlExpiredException} for an expired link, so HEAD and GET answer the same way.
	 */
	@Transactional(readOnly = true)
	public String getOriginalUrl(String code) {
		ShortUrl shortUrl = repository.findByCode(code).orElseThrow(() -> new ShortUrlNotFoundException(code));
		if (shortUrl.isExpiredAt(Instant.now(clock))) {
			throw new ShortUrlExpiredException(code);
		}
		return shortUrl.getOriginalUrl();
	}

	/**
	 * Link statistics; reading them never changes the click counter.
	 */
	@Transactional(readOnly = true)
	public ShortUrlDetailsResponse getDetails(String code) {
		return repository.findByCode(code)
				.map(entity -> ShortUrlDetailsResponse.from(entity, properties.baseUrl()))
				.orElseThrow(() -> new ShortUrlNotFoundException(code));
	}

}
