package pl.zsz.urlshortener.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pl.zsz.urlshortener.TestcontainersConfiguration;
import pl.zsz.urlshortener.model.ShortUrl;
import pl.zsz.urlshortener.repository.ShortUrlRepository;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = {"app.rate-limit.requests=3", "app.rate-limit.window=1m"})
class RateLimitIntegrationTest {

	private static final int LIMIT = 3;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ShortUrlRepository repository;

	@BeforeEach
	void cleanDatabase() {
		repository.deleteAll();
	}

	// The limiter keeps its state for the whole cached context, so every test uses its own client IP.

	@Test
	void shouldReturn429ProblemDetailWithRetryAfterWhenLimitIsExceeded() throws Exception {
		String ip = "203.0.113.10";
		for (int i = 0; i < LIMIT; i++) {
			mockMvc.perform(createLink(ip)).andExpect(status().isCreated());
		}

		mockMvc.perform(createLink(ip))
				.andExpect(status().isTooManyRequests())
				.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(result -> assertThat(Long.parseLong(result.getResponse().getHeader("Retry-After")))
						.isBetween(1L, 60L))
				.andExpect(jsonPath("$.status").value(429))
				.andExpect(jsonPath("$.title").value("Too Many Requests"))
				.andExpect(jsonPath("$.detail").value("Too many requests, please try again later"));

		assertThat(repository.count()).isEqualTo(LIMIT);
	}

	@Test
	void shouldExposeRetryAfterToAllowedCorsOrigin() throws Exception {
		String ip = "203.0.113.15";
		for (int i = 0; i < LIMIT; i++) {
			mockMvc.perform(createLink(ip));
		}

		mockMvc.perform(createLink(ip).header("Origin", "http://localhost:5173"))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
				.andExpect(header().string("Access-Control-Expose-Headers", "Retry-After"));
	}

	@Test
	void shouldCountInvalidRequestsTowardsLimit() throws Exception {
		String ip = "203.0.113.11";
		for (int i = 0; i < LIMIT; i++) {
			mockMvc.perform(post("/api/urls").with(remoteAddr(ip)).contentType(MediaType.APPLICATION_JSON)
							.content("{\"url\":\"not-a-url\"}"))
					.andExpect(status().isBadRequest());
		}

		mockMvc.perform(createLink(ip)).andExpect(status().isTooManyRequests());
	}

	@Test
	void shouldLimitEachClientIpSeparately() throws Exception {
		String blocked = "203.0.113.12";
		for (int i = 0; i < LIMIT; i++) {
			mockMvc.perform(createLink(blocked)).andExpect(status().isCreated());
		}
		mockMvc.perform(createLink(blocked)).andExpect(status().isTooManyRequests());

		mockMvc.perform(createLink("198.51.100.12")).andExpect(status().isCreated());
	}

	@Test
	void shouldIgnoreXForwardedForHeader() throws Exception {
		String ip = "203.0.113.13";
		for (int i = 0; i < LIMIT; i++) {
			mockMvc.perform(createLink(ip).header("X-Forwarded-For", "198.51.100." + i))
					.andExpect(status().isCreated());
		}

		mockMvc.perform(createLink(ip).header("X-Forwarded-For", "198.51.100.99"))
				.andExpect(status().isTooManyRequests());
	}

	@Test
	void shouldNotLimitRedirectsOrDetailsForBlockedClient() throws Exception {
		String ip = "203.0.113.14";
		for (int i = 0; i <= LIMIT; i++) {
			mockMvc.perform(createLink(ip));
		}
		mockMvc.perform(createLink(ip)).andExpect(status().isTooManyRequests());
		repository.saveAndFlush(ShortUrl.create("rate001", "https://example.com", Clock.systemUTC()));

		for (int i = 0; i < LIMIT * 3; i++) {
			mockMvc.perform(get("/rate001").with(remoteAddr(ip)))
					.andExpect(status().isFound())
					.andExpect(header().string("Location", "https://example.com"));
			mockMvc.perform(get("/api/urls/rate001").with(remoteAddr(ip)))
					.andExpect(status().isOk());
		}
	}

	private static MockHttpServletRequestBuilder createLink(String ip) {
		return post("/api/urls").with(remoteAddr(ip)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"url\":\"https://example.com\"}");
	}

	private static RequestPostProcessor remoteAddr(String ip) {
		return request -> {
			request.setRemoteAddr(ip);
			return request;
		};
	}

}
