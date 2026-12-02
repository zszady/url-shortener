package pl.zsz.urlshortener.controller;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import pl.zsz.urlshortener.TestcontainersConfiguration;
import pl.zsz.urlshortener.model.ShortUrl;
import pl.zsz.urlshortener.repository.ShortUrlRepository;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class CustomAliasIntegrationTest {

	@LocalServerPort
	private int port;

	@MockitoSpyBean
	private ShortUrlRepository repository;

	private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

	@BeforeEach
	void cleanDatabase() {
		repository.deleteAll();
	}

	@Test
	void shouldCreateLinkWithAliasAndRedirectThroughIt() throws Exception {
		HttpResponse<String> created = create("https://example.com/target", "my-link_1");

		assertThat(created.statusCode()).isEqualTo(201);
		assertThat(created.headers().firstValue("Location")).hasValue("/api/urls/my-link_1");
		assertThat((String) JsonPath.read(created.body(), "$.code")).isEqualTo("my-link_1");
		assertThat((String) JsonPath.read(created.body(), "$.shortUrl")).endsWith("/my-link_1");

		HttpResponse<String> redirect = get("/my-link_1");
		assertThat(redirect.statusCode()).isEqualTo(302);
		assertThat(redirect.headers().firstValue("Location")).hasValue("https://example.com/target");
		assertThat(repository.findByCode("my-link_1")).get().extracting(ShortUrl::getClickCount).isEqualTo(1L);
	}

	@Test
	void shouldReturn409WhenAliasIsAlreadyTaken() throws Exception {
		assertThat(create("https://example.com/first", "taken").statusCode()).isEqualTo(201);

		HttpResponse<String> conflict = create("https://example.com/second", "taken");

		assertThat(conflict.statusCode()).isEqualTo(409);
		assertThat(conflict.headers().firstValue("Content-Type")).hasValueSatisfying(
				type -> assertThat(type).startsWith("application/problem+json"));
		assertThat((String) JsonPath.read(conflict.body(), "$.detail")).isEqualTo("Alias is already taken");
		assertThat(repository.findByCode("taken")).get()
				.extracting(ShortUrl::getOriginalUrl).isEqualTo("https://example.com/first");
	}

	@Test
	void shouldReturn409WhenUniqueConstraintCatchesAliasRace() throws Exception {
		repository.saveAndFlush(ShortUrl.create("race-1", "https://other.example", Clock.systemUTC()));
		// Simulates a race: the first check says "free", the INSERT hits the UNIQUE constraint,
		// and the follow-up check after the failure sees the row (which really exists in the database).
		// doCallRealMethod is not possible here: the spy wraps a Spring Data interface proxy.
		doReturn(false).doReturn(true).when(repository).existsByCode("race-1");

		HttpResponse<String> conflict = create("https://example.com", "race-1");

		assertThat(conflict.statusCode()).isEqualTo(409);
		assertThat((String) JsonPath.read(conflict.body(), "$.detail")).isEqualTo("Alias is already taken");
		assertThat(repository.count()).isEqualTo(1);
	}

	@Test
	void shouldTreatAliasesAsCaseSensitive() throws Exception {
		assertThat(create("https://example.com/upper", "MyLink").statusCode()).isEqualTo(201);
		assertThat(create("https://example.com/lower", "mylink").statusCode()).isEqualTo(201);

		assertThat(get("/MyLink").headers().firstValue("Location")).hasValue("https://example.com/upper");
		assertThat(get("/mylink").headers().firstValue("Location")).hasValue("https://example.com/lower");
	}

	@ParameterizedTest
	@ValueSource(strings = {"api", "Actuator", "ADMIN", "assets", "error"})
	void shouldReturn400ForReservedAlias(String alias) throws Exception {
		HttpResponse<String> response = create("https://example.com", alias);

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat((String) JsonPath.read(response.body(), "$.detail")).isEqualTo("This alias is reserved");
		assertThat((String) JsonPath.read(response.body(), "$.errors[0].field")).isEqualTo("alias");
		assertThat((String) JsonPath.read(response.body(), "$.errors[0].message")).isEqualTo("This alias is reserved");
		assertThat(repository.count()).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = {"ab", "my.link", "my link", "a234567890123456789012345678901"})
	void shouldReturn400ForInvalidAlias(String alias) throws Exception {
		HttpResponse<String> response = create("https://example.com", alias);

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat((String) JsonPath.read(response.body(), "$.detail")).isEqualTo("The provided alias is invalid");
		assertThat(repository.count()).isZero();
	}

	private HttpResponse<String> create(String url, String alias) throws Exception {
		String body = "{\"url\":\"" + url + "\",\"alias\":\"" + alias + "\"}";
		HttpRequest request = HttpRequest.newBuilder(uri("/api/urls"))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body))
				.build();
		return client.send(request, HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> get(String path) throws Exception {
		return client.send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofString());
	}

	private URI uri(String path) {
		return URI.create("http://localhost:" + port + path);
	}

}
