package pl.zsz.urlshortener.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pl.zsz.urlshortener.config.AppProperties;
import pl.zsz.urlshortener.dto.ShortUrlDetailsResponse;
import pl.zsz.urlshortener.dto.ShortUrlResponse;
import pl.zsz.urlshortener.exception.CodeGenerationException;
import pl.zsz.urlshortener.exception.InvalidUrlException;
import pl.zsz.urlshortener.exception.ShortUrlNotFoundException;
import pl.zsz.urlshortener.service.ShortUrlService;

import java.time.Instant;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ShortUrlApiController.class)
// WebConfig (CORS) is part of the MVC slice and needs AppProperties, which the slice does not scan.
@EnableConfigurationProperties(AppProperties.class)
class ShortUrlApiControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ShortUrlService service;

	@Test
	void shouldReturn201WithLocationAndBody() throws Exception {
		when(service.create("https://example.com")).thenReturn(new ShortUrlResponse("aB3xY9k",
				"http://localhost:8080/aB3xY9k", "https://example.com", Instant.parse("2026-11-30T12:00:00Z")));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\"}"))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/urls/aB3xY9k"))
				.andExpect(jsonPath("$.code").value("aB3xY9k"))
				.andExpect(jsonPath("$.shortUrl").value("http://localhost:8080/aB3xY9k"))
				.andExpect(jsonPath("$.originalUrl").value("https://example.com"))
				.andExpect(jsonPath("$.createdAt").value("2026-11-30T12:00:00Z"));
	}

	@Test
	void shouldTrimUrlBeforePassingItToService() throws Exception {
		when(service.create("https://example.com")).thenReturn(new ShortUrlResponse("aB3xY9k",
				"http://localhost:8080/aB3xY9k", "https://example.com", Instant.parse("2026-11-30T12:00:00Z")));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"  https://example.com \\t\"}"))
				.andExpect(status().isCreated());

		verify(service).create("https://example.com");
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{\"url\":\"javascript:alert(1)\"}",
			"{\"url\":\"ftp://example.com\"}",
			"{\"url\":\"   \"}",
			"{\"url\":null}",
			"{}"
	})
	void shouldReturn400ProblemDetailForInvalidUrl(String body) throws Exception {
		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.detail").value("The provided URL is invalid"))
				.andExpect(jsonPath("$.errors[0].field").value("url"));

		verifyNoInteractions(service);
	}

	@Test
	void shouldReturn400ForUrlLongerThan2048Characters() throws Exception {
		String url = "https://example.com/" + "a".repeat(2049 - "https://example.com/".length());

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"" + url + "\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("The provided URL is invalid"))
				.andExpect(jsonPath("$.errors[*].message").value(hasItem("URL must be at most 2048 characters long")));
	}

	@ParameterizedTest
	@ValueSource(strings = {"{\"url\":", "not json", ""})
	void shouldReturn400ForMalformedBody(String body) throws Exception {
		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.detail").value("Malformed request body"));
	}

	@Test
	void shouldReturn400WhenPolicyRejectsUrl() throws Exception {
		when(service.create(anyString())).thenThrow(new InvalidUrlException("The URL must not point to this service"));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"http://localhost:8080/abc\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("The URL must not point to this service"));
	}

	@Test
	void shouldReturn503WhenCodeGenerationFails() throws Exception {
		when(service.create(anyString())).thenThrow(new CodeGenerationException("exhausted"));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\"}"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.detail").value("Could not generate a unique code, please try again"));
	}

	@Test
	void shouldReturn500WithGenericDetailForUnexpectedError() throws Exception {
		when(service.create(anyString())).thenThrow(new IllegalStateException("secret internal info"));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\"}"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.detail").value("An unexpected error occurred"));
	}

	@Test
	void shouldReturn405ProblemDetailForUnsupportedMethod() throws Exception {
		mockMvc.perform(get("/api/urls"))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(405));
	}

	@Test
	void shouldReturn415ProblemDetailForUnsupportedContentType() throws Exception {
		mockMvc.perform(post("/api/urls").contentType(MediaType.TEXT_PLAIN).content("https://example.com"))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(415));

		verifyNoInteractions(service);
	}

	@Test
	void shouldReturn200WithDetails() throws Exception {
		when(service.getDetails("aB3xY9k")).thenReturn(new ShortUrlDetailsResponse("aB3xY9k",
				"http://localhost:8080/aB3xY9k", "https://example.com", Instant.parse("2026-11-30T12:00:00.123456Z"),
				42, null));

		mockMvc.perform(get("/api/urls/aB3xY9k"))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.code").value("aB3xY9k"))
				.andExpect(jsonPath("$.shortUrl").value("http://localhost:8080/aB3xY9k"))
				.andExpect(jsonPath("$.originalUrl").value("https://example.com"))
				.andExpect(jsonPath("$.createdAt").value("2026-11-30T12:00:00.123456Z"))
				.andExpect(jsonPath("$.clickCount").value(42))
				// jsonPath().exists() treats an explicit null as missing, so check the raw body for the key.
				.andExpect(content().string(containsString("\"expiresAt\":null")))
				.andExpect(jsonPath("$.expiresAt").value(nullValue()));
	}

	@Test
	void shouldReturn404ProblemDetailForUnknownCode() throws Exception {
		when(service.getDetails("nope999")).thenThrow(new ShortUrlNotFoundException("nope999"));

		mockMvc.perform(get("/api/urls/nope999"))
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(404));
	}

	@Test
	void shouldAllowPreflightFromFrontendOrigin() throws Exception {
		mockMvc.perform(options("/api/urls/aB3xY9k")
						.header("Origin", "http://localhost:5173")
						.header("Access-Control-Request-Method", "GET"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
	}

	@Test
	void shouldRejectPreflightFromOtherOrigin() throws Exception {
		mockMvc.perform(options("/api/urls")
						.header("Origin", "http://evil.example")
						.header("Access-Control-Request-Method", "POST"))
				.andExpect(status().isForbidden())
				.andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
	}

	@Test
	void shouldRejectPreflightForDisallowedMethod() throws Exception {
		mockMvc.perform(options("/api/urls")
						.header("Origin", "http://localhost:5173")
						.header("Access-Control-Request-Method", "DELETE"))
				.andExpect(status().isForbidden());
	}

	@Test
	void shouldAddCorsHeaderToActualRequestFromFrontendOrigin() throws Exception {
		when(service.getDetails("aB3xY9k")).thenReturn(new ShortUrlDetailsResponse("aB3xY9k",
				"http://localhost:8080/aB3xY9k", "https://example.com", Instant.parse("2026-11-30T12:00:00Z"), 0, null));

		mockMvc.perform(get("/api/urls/aB3xY9k").header("Origin", "http://localhost:5173"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
	}

	@Test
	void shouldRejectActualRequestFromOtherOrigin() throws Exception {
		mockMvc.perform(get("/api/urls/aB3xY9k").header("Origin", "http://evil.example"))
				.andExpect(status().isForbidden())
				.andExpect(header().doesNotExist("Access-Control-Allow-Origin"));

		verifyNoInteractions(service);
	}

}
