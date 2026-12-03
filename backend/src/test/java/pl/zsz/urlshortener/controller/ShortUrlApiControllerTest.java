package pl.zsz.urlshortener.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pl.zsz.urlshortener.config.AppProperties;
import pl.zsz.urlshortener.config.ClockConfig;
import pl.zsz.urlshortener.dto.ShortUrlDetailsResponse;
import pl.zsz.urlshortener.dto.ShortUrlResponse;
import pl.zsz.urlshortener.exception.AliasAlreadyExistsException;
import pl.zsz.urlshortener.exception.CodeGenerationException;
import pl.zsz.urlshortener.exception.InvalidExpirationException;
import pl.zsz.urlshortener.exception.InvalidUrlException;
import pl.zsz.urlshortener.exception.ReservedAliasException;
import pl.zsz.urlshortener.exception.ShortUrlNotFoundException;
import pl.zsz.urlshortener.service.ShortUrlService;

import java.time.Instant;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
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
// RateLimitInterceptor (registered by WebConfig) needs a Clock, which lives in a plain @Configuration.
@Import(ClockConfig.class)
class ShortUrlApiControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ShortUrlService service;

	@Test
	void shouldReturn201WithLocationAndBody() throws Exception {
		when(service.create("https://example.com", null, null)).thenReturn(new ShortUrlResponse("aB3xY9k",
				"http://localhost:8080/aB3xY9k", "https://example.com", Instant.parse("2026-11-30T12:00:00Z"), null));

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
		when(service.create("https://example.com", null, null)).thenReturn(new ShortUrlResponse("aB3xY9k",
				"http://localhost:8080/aB3xY9k", "https://example.com", Instant.parse("2026-11-30T12:00:00Z"), null));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"  https://example.com \\t\"}"))
				.andExpect(status().isCreated());

		verify(service).create("https://example.com", null, null);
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
		when(service.create(anyString(), any(), any())).thenThrow(new InvalidUrlException("The URL must not point to this service"));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"http://localhost:8080/abc\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("The URL must not point to this service"));
	}

	@Test
	void shouldPassAliasToServiceAndReturn201() throws Exception {
		when(service.create("https://example.com", "my-link_1", null)).thenReturn(new ShortUrlResponse("my-link_1",
				"http://localhost:8080/my-link_1", "https://example.com", Instant.parse("2026-11-30T12:00:00Z"), null));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\",\"alias\":\" my-link_1 \"}"))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/urls/my-link_1"))
				.andExpect(jsonPath("$.code").value("my-link_1"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"\"\"", "\"   \"", "null"})
	void shouldTreatBlankAliasAsNoAlias(String alias) throws Exception {
		when(service.create("https://example.com", null, null)).thenReturn(new ShortUrlResponse("aB3xY9k",
				"http://localhost:8080/aB3xY9k", "https://example.com", Instant.parse("2026-11-30T12:00:00Z"), null));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\",\"alias\":" + alias + "}"))
				.andExpect(status().isCreated());

		verify(service).create("https://example.com", null, null);
	}

	@ParameterizedTest
	@ValueSource(strings = {"ab", "a234567890123456789012345678901", "my link", "my.link", "my/link", "za\u017c\u00f3\u0142\u0107",
			"a%20b"})
	void shouldReturn400ProblemDetailForInvalidAlias(String alias) throws Exception {
		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\",\"alias\":\"" + alias + "\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.detail").value("The provided alias is invalid"))
				.andExpect(jsonPath("$.errors[0].field").value("alias"))
				.andExpect(jsonPath("$.errors[0].message").value(
						"Alias must be 3-30 characters long and contain only letters, digits, '-' or '_'"));

		verifyNoInteractions(service);
	}

	@Test
	void shouldKeepUrlDetailWhenBothUrlAndAliasAreInvalid() throws Exception {
		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"ftp://example.com\",\"alias\":\"x\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("The provided URL is invalid"))
				.andExpect(jsonPath("$.errors[*].field").value(hasItem("alias")))
				.andExpect(jsonPath("$.errors[*].field").value(hasItem("url")));
	}

	@Test
	void shouldReturn400WhenAliasIsReserved() throws Exception {
		when(service.create(anyString(), any(), any())).thenThrow(new ReservedAliasException("API"));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\",\"alias\":\"API\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.detail").value("This alias is reserved"))
				.andExpect(jsonPath("$.errors.length()").value(1))
				.andExpect(jsonPath("$.errors[0].field").value("alias"))
				.andExpect(jsonPath("$.errors[0].message").value("This alias is reserved"));
	}

	@Test
	void shouldReturn409WhenAliasIsTaken() throws Exception {
		when(service.create(anyString(), any(), any())).thenThrow(new AliasAlreadyExistsException("taken"));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\",\"alias\":\"taken\"}"))
				.andExpect(status().isConflict())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.detail").value("Alias is already taken"));
	}

	@Test
	void shouldReturn503WhenCodeGenerationFails() throws Exception {
		when(service.create(anyString(), any(), any())).thenThrow(new CodeGenerationException("exhausted"));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\"}"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.detail").value("Could not generate a unique code, please try again"));
	}

	@Test
	void shouldReturn500WithGenericDetailForUnexpectedError() throws Exception {
		when(service.create(anyString(), any(), any())).thenThrow(new IllegalStateException("secret internal info"));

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

	@Test
	void shouldPassExpiresAtWithOffsetAsUtcInstantAndReturnIt() throws Exception {
		Instant expiresAt = Instant.parse("2099-01-01T10:00:00Z");
		when(service.create("https://example.com", null, expiresAt)).thenReturn(new ShortUrlResponse("aB3xY9k",
				"http://localhost:8080/aB3xY9k", "https://example.com", Instant.parse("2026-11-30T12:00:00Z"), expiresAt));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\",\"expiresAt\":\"2099-01-01T12:00:00+02:00\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.expiresAt").value("2099-01-01T10:00:00Z"));
	}

	@Test
	void shouldReturnNullExpiresAtWhenNotProvided() throws Exception {
		when(service.create("https://example.com", null, null)).thenReturn(new ShortUrlResponse("aB3xY9k",
				"http://localhost:8080/aB3xY9k", "https://example.com", Instant.parse("2026-11-30T12:00:00Z"), null));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.expiresAt").value(nullValue()));
	}

	@Test
	void shouldReturn400WhenExpiresAtIsInThePast() throws Exception {
		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\",\"expiresAt\":\"2020-01-01T00:00:00Z\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.detail").value("The provided expiration date is invalid"))
				.andExpect(jsonPath("$.errors.length()").value(1))
				.andExpect(jsonPath("$.errors[0].field").value("expiresAt"))
				.andExpect(jsonPath("$.errors[0].message").value("Expiration date must be in the future"));

		verifyNoInteractions(service);
	}

	@ParameterizedTest
	@ValueSource(strings = {"2099-01-01", "2099-01-01T10:00:00", "tomorrow", "2099-13-01T00:00:00Z"})
	void shouldReturn400MalformedBodyForBadExpiresAtFormat(String expiresAt) throws Exception {
		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\",\"expiresAt\":\"" + expiresAt + "\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("Malformed request body"));

		verifyNoInteractions(service);
	}

	@Test
	void shouldReturn400WhenServiceRejectsExpiresAt() throws Exception {
		when(service.create(anyString(), any(), any()))
				.thenThrow(new InvalidExpirationException("Expiration date must not be later than 9999-12-31T23:59:59Z"));

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\",\"expiresAt\":\"+10000-01-01T00:00:00Z\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("The provided expiration date is invalid"))
				.andExpect(jsonPath("$.errors[0].field").value("expiresAt"))
				.andExpect(jsonPath("$.errors[0].message")
						.value("Expiration date must not be later than 9999-12-31T23:59:59Z"));
	}

}
