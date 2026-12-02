package pl.zsz.urlshortener.observability;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pl.zsz.urlshortener.TestcontainersConfiguration;
import pl.zsz.urlshortener.service.CodeGenerator;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs with the "prod" profile, so console logs are structured JSON exactly as in production.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("prod")
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class ObservabilityIntegrationTest {

	private static final String SECRET_QUERY = "token=s3cr3t";

	/**
	 * Logback is configured once per JVM and cached test contexts never reset it, so without this the
	 * "prod" JSON format would only apply when this class happens to start the first context.
	 */
	@BeforeAll
	static void resetLoggingSoProdProfileReconfiguresIt() {
		LoggingSystem.get(ObservabilityIntegrationTest.class.getClassLoader()).cleanUp();
	}

	/**
	 * Symmetric reset: lets the next newly created context configure Logback again (default text format)
	 * instead of inheriting this class's JSON setup.
	 */
	@AfterAll
	static void resetLogging() {
		LoggingSystem.get(ObservabilityIntegrationTest.class.getClassLoader()).cleanUp();
	}

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private CodeGenerator codeGenerator;

	@Test
	void shouldLogCreationAsJsonWithCodeAndHostButWithoutQueryString(CapturedOutput output) throws Exception {
		when(codeGenerator.generate()).thenReturn("obs1234");

		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com/path?" + SECRET_QUERY + "\"}"))
				.andExpect(status().isCreated());

		String line = lineContaining(output, "Short URL created");
		assertThat(line).startsWith("{").endsWith("}")
				.contains("\"@timestamp\"", "\"level\":\"INFO\"",
						"\"logger_name\":\"pl.zsz.urlshortener.service.ShortUrlService\"",
						"\"message\":", "\"code\":\"obs1234\"", "\"targetHost\":\"example.com\"");
		assertThat(output.getAll()).doesNotContain(SECRET_QUERY);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"ftp://example.com/file?" + SECRET_QUERY, // syntax: @ValidUrl
			"http://localhost:8080/loop?" + SECRET_QUERY // policy: points to this service
	})
	void shouldLogRejectedUrlAsWarnWithoutTheUrl(String url, CapturedOutput output) throws Exception {
		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"" + url + "\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.trace").doesNotExist());

		assertThat(lineContaining(output, "GlobalExceptionHandler")).contains("\"level\":\"WARN\"");
		assertThat(output.getAll()).doesNotContain(SECRET_QUERY);
	}

	@Test
	void shouldLogMalformedBodyAsWarnWithoutBodyFragment(CapturedOutput output) throws Exception {
		mockMvc.perform(post("/api/urls").contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"https://example.com/?" + SECRET_QUERY + "\""))
				.andExpect(status().isBadRequest());

		assertThat(lineContaining(output, "Malformed request body")).contains("\"level\":\"WARN\"");
		assertThat(output.getAll()).doesNotContain(SECRET_QUERY);
	}

	@ParameterizedTest
	@ValueSource(strings = {"/actuator/env", "/actuator/beans", "/actuator/info", "/actuator/metrics",
			"/actuator/configprops", "/actuator/loggers", "/actuator/heapdump"})
	void shouldNotExposeActuatorEndpointsOtherThanHealth(String path) throws Exception {
		mockMvc.perform(get(path)).andExpect(status().isNotFound());
	}

	@Test
	void shouldExposeHealthWithoutDetails() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.components").doesNotExist())
				.andExpect(jsonPath("$.details").doesNotExist());
	}

	@Test
	void shouldServeActuatorRootFromActuatorNotFromRedirectController() throws Exception {
		// "actuator" matches the redirect code regex; the actuator mapping must win and list only health.
		mockMvc.perform(get("/actuator"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$._links.health").exists())
				.andExpect(jsonPath("$._links.env").doesNotExist());
	}

	private static String lineContaining(CapturedOutput output, String text) {
		return Arrays.stream(output.getAll().split("\\R"))
				.filter(line -> line.contains(text))
				.findFirst()
				.orElseThrow(() -> new AssertionError("No log line containing: " + text))
				.trim();
	}

}
