package pl.zsz.urlshortener.controller;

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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class RedirectIntegrationTest {

	private static final int PARALLEL_REQUESTS = 50;

	@LocalServerPort
	private int port;

	@Autowired
	private ShortUrlRepository repository;

	// Redirects are not followed: the assertions check the 302 itself, not the target page.
	private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

	@BeforeEach
	void setUp() {
		repository.deleteAll();
		repository.saveAndFlush(ShortUrl.create("abc1234", "https://example.com/path", Clock.systemUTC()));
	}

	@Test
	void shouldRedirectAndIncrementClickCount() throws Exception {
		HttpResponse<Void> response = send("GET", "/abc1234");

		assertThat(response.statusCode()).isEqualTo(302);
		assertThat(response.headers().firstValue("Location")).hasValue("https://example.com/path");
		assertThat(response.headers().firstValue("Cache-Control")).hasValue("no-store");
		assertThat(clickCount()).isEqualTo(1);
	}

	@Test
	void shouldNotIncrementClickCountOnHead() throws Exception {
		HttpResponse<Void> response = send("HEAD", "/abc1234");

		assertThat(response.statusCode()).isEqualTo(302);
		assertThat(response.headers().firstValue("Location")).hasValue("https://example.com/path");
		assertThat(clickCount()).isZero();
	}

	@Test
	void shouldReturn404ForUnknownCode() throws Exception {
		assertThat(send("GET", "/nope999").statusCode()).isEqualTo(404);
	}

	@Test
	void shouldKeepActuatorHealthReachable() throws Exception {
		assertThat(send("GET", "/actuator/health").statusCode()).isEqualTo(200);
	}

	@Test
	void shouldCountEveryConcurrentRedirect() throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Integer>> results = new ArrayList<>();
		try (ExecutorService executor = Executors.newFixedThreadPool(PARALLEL_REQUESTS)) {
			for (int i = 0; i < PARALLEL_REQUESTS; i++) {
				results.add(executor.submit(() -> {
					start.await();
					return send("GET", "/abc1234").statusCode();
				}));
			}
			start.countDown();
			for (Future<Integer> result : results) {
				assertThat(result.get(30, TimeUnit.SECONDS)).isEqualTo(302);
			}
		}

		assertThat(clickCount()).isEqualTo(PARALLEL_REQUESTS);
	}

	private HttpResponse<Void> send(String method, String path) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
				.method(method, HttpRequest.BodyPublishers.noBody())
				.build();
		return client.send(request, HttpResponse.BodyHandlers.discarding());
	}

	private long clickCount() {
		return repository.findByCode("abc1234").orElseThrow().getClickCount();
	}

	@Test
	void shouldSendAsciiLocationForNonAsciiUrlCreatedViaApi() throws Exception {
		HttpRequest post = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/urls"))
				.header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
				.POST(HttpRequest.BodyPublishers.ofString("{\"url\":\"https://example.com/zażółć\"}"))
				.build();
		String body = client.send(post, HttpResponse.BodyHandlers.ofString()).body();
		String code = com.jayway.jsonpath.JsonPath.read(body, "$.code");

		HttpResponse<Void> response = send("GET", "/" + code);

		assertThat(response.statusCode()).isEqualTo(302);
		assertThat(response.headers().firstValue("Location"))
				.hasValue("https://example.com/za%C5%BC%C3%B3%C5%82%C4%87");
	}

}
