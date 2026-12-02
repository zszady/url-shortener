package pl.zsz.urlshortener.controller;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.zsz.urlshortener.dto.CreateShortUrlRequest;
import pl.zsz.urlshortener.dto.ShortUrlDetailsResponse;
import pl.zsz.urlshortener.dto.ShortUrlResponse;
import pl.zsz.urlshortener.service.ShortUrlService;

import java.net.URI;

@RestController
@RequestMapping("/api/urls")
public class ShortUrlApiController {

	private final ShortUrlService service;

	public ShortUrlApiController(ShortUrlService service) {
		this.service = service;
	}

	@PostMapping
	public ResponseEntity<ShortUrlResponse> create(@Valid @RequestBody CreateShortUrlRequest request) {
		ShortUrlResponse response = service.create(request.url(), request.alias(), request.expiresAt());
		return ResponseEntity.created(URI.create("/api/urls/" + response.code())).body(response);
	}

	@GetMapping("/{code}")
	public ShortUrlDetailsResponse details(@PathVariable String code) {
		return service.getDetails(code);
	}

}
