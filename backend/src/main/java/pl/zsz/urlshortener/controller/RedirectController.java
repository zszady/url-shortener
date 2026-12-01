package pl.zsz.urlshortener.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import pl.zsz.urlshortener.service.ShortUrlService;

import java.net.URI;

@RestController
public class RedirectController {

	// No dot allowed, so /favicon.ico, /robots.txt etc. never match; /api/** and /actuator/** have more segments.
	private static final String CODE_PATH = "/{code:[a-zA-Z0-9_-]{3,30}}";

	private final ShortUrlService service;

	public RedirectController(ShortUrlService service) {
		this.service = service;
	}

	@GetMapping(CODE_PATH)
	public ResponseEntity<Void> redirect(@PathVariable String code) {
		return found(service.resolveForRedirect(code));
	}

	// Explicit HEAD mapping takes precedence over Spring's implicit HEAD-via-GET, so HEAD does not count a click (R-6).
	@RequestMapping(value = CODE_PATH, method = RequestMethod.HEAD)
	public ResponseEntity<Void> head(@PathVariable String code) {
		return found(service.getOriginalUrl(code));
	}

	private static ResponseEntity<Void> found(String originalUrl) {
		return ResponseEntity.status(HttpStatus.FOUND)
				.location(URI.create(originalUrl))
				.header(HttpHeaders.CACHE_CONTROL, "no-store")
				.build();
	}

}
