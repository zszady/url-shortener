package pl.zsz.urlshortener.controller;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import pl.zsz.urlshortener.TestcontainersConfiguration;
import pl.zsz.urlshortener.model.ShortUrl;
import pl.zsz.urlshortener.repository.ShortUrlRepository;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class LinkExpirationIntegrationTest {

	private static final Instant EXPIRED_AT = Instant.parse("2025-01-01T00:00:00Z");

	@LocalServerPort
	private int port;

	@Autowired
	private ShortUrlRepository repository;

	private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

	@BeforeEach
	void setUp() {
		repository.deleteAll();
		// Inserted directly: the API itself refuses an expiry in the past.
		repository.saveAndFlush(ShortUrl.create("expired1", "https://example.com/old", EXPIRED_AT,
				Clock.fixed(EXPIRED_AT.minus(1, ChronoUnit.DAYS), ZoneOffset.UTC)));
	}

	@Test
	void shouldReturn410WithoutCountingClickForExpiredLink() throws Exception {
		HttpResponse<String> response = send(request("/expired1").GET());

		assertThat(response.statusCode()).isEqualTo(410);
		assertThat(response.headers().firstValue("Content-Type"))
				.hasValueSatisfying(type -> assertThat(type).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE));
		assertThat(JsonPath.<String>read(response.body(), "$.detail")).isEqualTo("Short URL has expired");
		assertThat(response.headers().firstValue("Location")).isEmpty();
		assertThat(clickCount("expired1")).isZero();
	}

	@Test
	void shouldReturn410OnHeadForExpiredLink() throws Exception {
		HttpResponse<String> response = send(request("/expired1").method("HEAD", HttpRequest.BodyPublishers.noBody()));

		assertThat(response.statusCode()).isEqualTo(410);
		assertThat(clickCount("expired1")).isZero();
	}

	@Test
	void shouldStillReturnDetailsOfExpiredLink() throws Exception {
		HttpResponse<String> response = send(request("/api/urls/expired1").GET());

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(JsonPath.<String>read(response.body(), "$.expiresAt")).isEqualTo("2025-01-01T00:00:00Z");
		assertThat(JsonPath.<Integer>read(response.body(), "$.clickCount")).isZero();
	}

	@Test
	void shouldCreateLinkWithFutureExpiryAndRedirect() throws Exception {
		HttpResponse<String> created = post("{\"url\":\"https://example.com/new\",\"expiresAt\":\"2099-06-01T14:00:00+02:00\"}");

		assertThat(created.statusCode()).isEqualTo(201);
		assertThat(JsonPath.<String>read(created.body(), "$.expiresAt")).isEqualTo("2099-06-01T12:00:00Z");
		String code = JsonPath.read(created.body(), "$.code");
		assertThat(repository.findByCode(code).orElseThrow().getExpiresAt())
				.isEqualTo(Instant.parse("2099-06-01T12:00:00Z"));

		assertThat(send(request("/" + code).GET()).statusCode()).isEqualTo(302);
		assertThat(clickCount(code)).isEqualTo(1);
	}

	@Test
	void shouldReturn400ForExpiryInThePast() throws Exception {
		HttpResponse<String> response = post("{\"url\":\"https://example.com\",\"expiresAt\":\"2020-01-01T00:00:00Z\"}");

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(JsonPath.<String>read(response.body(), "$.detail")).isEqualTo("The provided expiration date is invalid");
		assertThat(repository.count()).isEqualTo(1);
	}

	@Test
	void shouldReturn400ForExpiryBeyondYear9999() throws Exception {
		HttpResponse<String> response = post("{\"url\":\"https://example.com\",\"expiresAt\":\"+10000-01-01T00:00:00Z\"}");

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(JsonPath.<String>read(response.body(), "$.errors[0].field")).isEqualTo("expiresAt");
	}

	private HttpResponse<String> post(String json) throws Exception {
		return send(request("/api/urls").header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
				.POST(HttpRequest.BodyPublishers.ofString(json)));
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
	}

	private HttpResponse<String> send(HttpRequest.Builder builder) throws Exception {
		return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
	}

	private long clickCount(String code) {
		return repository.findByCode(code).orElseThrow().getClickCount();
	}

}
