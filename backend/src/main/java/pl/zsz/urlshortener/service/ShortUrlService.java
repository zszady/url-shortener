package pl.zsz.urlshortener.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.zsz.urlshortener.config.AppProperties;
import pl.zsz.urlshortener.dto.ShortUrlDetailsResponse;
import pl.zsz.urlshortener.dto.ShortUrlResponse;
import pl.zsz.urlshortener.exception.CodeGenerationException;
import pl.zsz.urlshortener.exception.ShortUrlNotFoundException;
import pl.zsz.urlshortener.model.ShortUrl;
import pl.zsz.urlshortener.repository.ShortUrlRepository;

import java.net.URI;
import java.time.Clock;

@Service
public class ShortUrlService {

	static final int MAX_ATTEMPTS = 5;

	private static final Logger log = LoggerFactory.getLogger(ShortUrlService.class);

	private final ShortUrlRepository repository;
	private final CodeGenerator codeGenerator;
	private final UrlPolicy urlPolicy;
	private final AppProperties properties;
	private final Clock clock;

	public ShortUrlService(ShortUrlRepository repository, CodeGenerator codeGenerator, UrlPolicy urlPolicy,
			AppProperties properties, Clock clock) {
		this.repository = repository;
		this.codeGenerator = codeGenerator;
		this.urlPolicy = urlPolicy;
		this.properties = properties;
		this.clock = clock;
	}

	/**
	 * Intentionally not {@code @Transactional}: a failed saveAndFlush marks the surrounding transaction
	 * as rollback-only, so every attempt must run in its own (repository-level) transaction.
	 */
	public ShortUrlResponse create(String url) {
		urlPolicy.check(url);
		// Safe after the policy check, which already parsed the same string with URI.create.
		String targetHost = URI.create(url).getHost();
		for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
			String code = codeGenerator.generate();
			if (repository.existsByCode(code)) {
				continue;
			}
			try {
				ShortUrl saved = repository.saveAndFlush(ShortUrl.create(code, url, clock));
				// Key-value pairs become separate JSON fields in structured logs; the message keeps them readable locally.
				log.atInfo().addKeyValue("code", code).addKeyValue("targetHost", targetHost)
						.log("Short URL created: code={}, targetHost={}", code, targetHost);
				return ShortUrlResponse.from(saved, properties.baseUrl());
			} catch (DataIntegrityViolationException e) {
				// Another request inserted the same code between existsByCode and the INSERT.
				log.debug("Code collision on insert: code={}", code);
			}
		}
		log.error("Could not generate a unique code after {} attempts", MAX_ATTEMPTS);
		throw new CodeGenerationException("Could not generate a unique code after " + MAX_ATTEMPTS + " attempts");
	}

	/**
	 * Returns the target URL and counts the click with an atomic UPDATE (no read-modify-write in Java).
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
	 */
	@Transactional(readOnly = true)
	public String getOriginalUrl(String code) {
		return repository.findByCode(code)
				.map(ShortUrl::getOriginalUrl)
				.orElseThrow(() -> new ShortUrlNotFoundException(code));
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
