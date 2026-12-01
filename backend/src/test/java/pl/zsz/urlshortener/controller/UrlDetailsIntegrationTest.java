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
import pl.zsz.urlshortener.repository.ShortUrlRepository;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class UrlDetailsIntegrationTest {

	@LocalServerPort
	private int port;

	@Autowired
	private ShortUrlRepository repository;

	private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

	@BeforeEach
	void setUp() {
		repository.deleteAll();
	}

	@Test
	void shouldCountRedirectsButNotDetailReads() throws Exception {
		String created = send(HttpRequest.newBuilder(uri("/api/urls"))
				.header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
				.POST(HttpRequest.BodyPublishers.ofString("{\"url\":\"https://example.com/a?b=1\"}"))).body();
		String code = JsonPath.read(created, "$.code");
		String createdAt = JsonPath.read(created, "$.createdAt");

		assertThat(send(HttpRequest.newBuilder(uri("/" + code)).GET()).statusCode()).isEqualTo(302);
		assertThat(send(HttpRequest.newBuilder(uri("/" + code)).GET()).statusCode()).isEqualTo(302);

		HttpResponse<String> first = send(HttpRequest.newBuilder(uri("/api/urls/" + code)).GET());
		HttpResponse<String> second = send(HttpRequest.newBuilder(uri("/api/urls/" + code)).GET());

		assertThat(first.statusCode()).isEqualTo(200);
		String body = second.body();
		assertThat(JsonPath.<Integer>read(body, "$.clickCount")).isEqualTo(2);
		assertThat(JsonPath.<String>read(body, "$.code")).isEqualTo(code);
		assertThat(JsonPath.<String>read(body, "$.shortUrl")).isEqualTo("http://localhost:8080/" + code);
		assertThat(JsonPath.<String>read(body, "$.originalUrl")).isEqualTo("https://example.com/a?b=1");
		assertThat(JsonPath.<String>read(body, "$.createdAt")).isEqualTo(createdAt).endsWith("Z");
		assertThat(body).contains("\"expiresAt\":null");
	}

	@Test
	void shouldReturn404ForUnknownCode() throws Exception {
		HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/api/urls/nope999")).GET());

		assertThat(response.statusCode()).isEqualTo(404);
		assertThat(response.headers().firstValue("Content-Type"))
				.hasValueSatisfying(type -> assertThat(type).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE));
	}

	private URI uri(String path) {
		return URI.create("http://localhost:" + port + path);
	}

	private HttpResponse<String> send(HttpRequest.Builder builder) throws Exception {
		return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
	}

}
