package pl.zsz.urlshortener.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import pl.zsz.urlshortener.TestcontainersConfiguration;
import pl.zsz.urlshortener.model.ShortUrl;
import pl.zsz.urlshortener.repository.ShortUrlRepository;
import pl.zsz.urlshortener.service.CodeGenerator;

import com.jayway.jsonpath.JsonPath;

import java.time.Clock;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = "app.base-url=https://sho.rt")
class ShortUrlApiIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoSpyBean
	private ShortUrlRepository repository;

	@MockitoBean
	private CodeGenerator codeGenerator;

	@BeforeEach
	void cleanDatabase() {
		repository.deleteAll();
	}

	@Test
	void shouldPersistTrimmedUrlAndBuildShortUrlFromBaseUrl() throws Exception {
		when(codeGenerator.generate()).thenReturn("abc1234");

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"  https://example.com/path?q=1  \"}"))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/urls/abc1234"))
				.andExpect(jsonPath("$.code").value("abc1234"))
				.andExpect(jsonPath("$.shortUrl").value("https://sho.rt/abc1234"))
				.andExpect(jsonPath("$.originalUrl").value("https://example.com/path?q=1"))
				.andExpect(jsonPath("$.createdAt").isNotEmpty());

		assertThat(repository.findByCode("abc1234"))
				.get()
				.extracting(ShortUrl::getOriginalUrl, ShortUrl::getClickCount)
				.containsExactly("https://example.com/path?q=1", 0L);
	}

	@Test
	void shouldRetryInNewTransactionAfterUniqueConstraintViolation() throws Exception {
		repository.saveAndFlush(ShortUrl.create("taken01", "https://other.example", Clock.systemUTC()));
		when(codeGenerator.generate()).thenReturn("taken01", "free001");
		// Simulates a race: the check says "free", but the INSERT hits the UNIQUE constraint.
		doReturn(false).when(repository).existsByCode("taken01");

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.code").value("free001"));

		assertThat(repository.count()).isEqualTo(2);
	}

	@Test
	void shouldReturn400WhenUrlPointsToThisService() throws Exception {
		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://sho.rt/abc\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("The URL must not point to this service"));

		assertThat(repository.count()).isZero();
	}

	@Test
	void shouldReturnCreatedAtEqualToPersistedValue() throws Exception {
		when(codeGenerator.generate()).thenReturn("time001");

		String body = mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com\"}"))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();

		Instant fromResponse = Instant.parse(JsonPath.read(body, "$.createdAt"));
		assertThat(repository.findByCode("time001")).get()
				.extracting(ShortUrl::getCreatedAt)
				.isEqualTo(fromResponse);
	}

}
