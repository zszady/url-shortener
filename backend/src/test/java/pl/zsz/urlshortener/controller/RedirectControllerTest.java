package pl.zsz.urlshortener.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pl.zsz.urlshortener.config.AppProperties;
import pl.zsz.urlshortener.config.ClockConfig;
import pl.zsz.urlshortener.exception.ShortUrlExpiredException;
import pl.zsz.urlshortener.exception.ShortUrlNotFoundException;
import pl.zsz.urlshortener.service.ShortUrlService;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RedirectController.class)
// WebConfig (CORS) is part of the MVC slice and needs AppProperties, which the slice does not scan.
@EnableConfigurationProperties(AppProperties.class)
// RateLimitInterceptor (registered by WebConfig) needs a Clock, which lives in a plain @Configuration.
@Import(ClockConfig.class)
class RedirectControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ShortUrlService service;

	@Test
	void shouldRedirectWith302AndNoStore() throws Exception {
		when(service.resolveForRedirect("aB3xY9k")).thenReturn("https://example.com/path?q=1");

		mockMvc.perform(get("/aB3xY9k"))
				.andExpect(status().isFound())
				.andExpect(header().string("Location", "https://example.com/path?q=1"))
				.andExpect(header().string("Cache-Control", "no-store"));
	}

	@Test
	void shouldReturn404ProblemDetailWhenCodeDoesNotExist() throws Exception {
		when(service.resolveForRedirect("missing")).thenThrow(new ShortUrlNotFoundException("missing"));

		mockMvc.perform(get("/missing"))
				.andExpect(status().isNotFound())
				.andExpect(header().string("Content-Type", "application/problem+json"))
				.andExpect(jsonPath("$.status").value(404))
				.andExpect(jsonPath("$.detail").value("Short URL with code 'missing' not found"));
	}

	@Test
	void shouldNotIncrementOnHead() throws Exception {
		when(service.getOriginalUrl("aB3xY9k")).thenReturn("https://example.com");

		mockMvc.perform(head("/aB3xY9k"))
				.andExpect(status().isFound())
				.andExpect(header().string("Location", "https://example.com"))
				.andExpect(header().string("Cache-Control", "no-store"));

		verify(service, never()).resolveForRedirect(anyString());
	}

	@Test
	void shouldReturn404OnHeadWhenCodeDoesNotExist() throws Exception {
		when(service.getOriginalUrl("missing")).thenThrow(new ShortUrlNotFoundException("missing"));

		mockMvc.perform(head("/missing")).andExpect(status().isNotFound());
	}

	@ParameterizedTest
	@ValueSource(strings = {"/favicon.ico", "/robots.txt", "/ab", "/actuator/health", "/api/urls/abc1234"})
	void shouldNotRouteNonCodePathsToRedirect(String path) throws Exception {
		mockMvc.perform(get(path)).andExpect(status().isNotFound());

		verifyNoInteractions(service);
	}

	@ParameterizedTest
	@CsvSource({
			"https://example.com/zażółć, https://example.com/za%C5%BC%C3%B3%C5%82%C4%87",
			"https://example.com/a%20b, https://example.com/a%20b"
	})
	void shouldPercentEncodeNonAsciiLocationWithoutDoubleEncoding(String original, String expected) throws Exception {
		when(service.resolveForRedirect("aB3xY9k")).thenReturn(original);

		mockMvc.perform(get("/aB3xY9k"))
				.andExpect(status().isFound())
				.andExpect(header().string("Location", expected));
	}

	@Test
	void shouldReturn410ProblemDetailWhenLinkExpired() throws Exception {
		when(service.resolveForRedirect("old1234")).thenThrow(new ShortUrlExpiredException("old1234"));

		mockMvc.perform(get("/old1234"))
				.andExpect(status().isGone())
				.andExpect(header().string("Content-Type", "application/problem+json"))
				.andExpect(jsonPath("$.status").value(410))
				.andExpect(jsonPath("$.detail").value("Short URL has expired"));
	}

	@Test
	void shouldReturn410OnHeadWhenLinkExpired() throws Exception {
		when(service.getOriginalUrl("old1234")).thenThrow(new ShortUrlExpiredException("old1234"));

		mockMvc.perform(head("/old1234")).andExpect(status().isGone());

		verify(service, never()).resolveForRedirect(anyString());
	}

}
