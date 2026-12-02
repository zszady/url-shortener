import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Minimal NFR-1 load test (no dependencies). Run with: java docs/perf/RedirectLoadTest.java [baseUrl] [requests] [warmup] [concurrency]
 * Creates one short link, then measures latency of GET /{code} without following redirects.
 */
public class RedirectLoadTest {

	public static void main(String[] args) throws Exception {
		String baseUrl = args.length > 0 ? args[0] : "http://localhost:8081";
		int requests = args.length > 1 ? Integer.parseInt(args[1]) : 2000;
		int warmup = args.length > 2 ? Integer.parseInt(args[2]) : 1000;
		int concurrency = args.length > 3 ? Integer.parseInt(args[3]) : 1;

		HttpClient client = HttpClient.newBuilder()
				.followRedirects(HttpClient.Redirect.NEVER)
				.connectTimeout(Duration.ofSeconds(5))
				.build();

		String code = createLink(client, baseUrl);
		HttpRequest redirect = HttpRequest.newBuilder(URI.create(baseUrl + "/" + code)).GET().build();

		for (int i = 0; i < warmup; i++) {
			send(client, redirect);
		}

		List<Long> latenciesNanos = Collections.synchronizedList(new ArrayList<>(requests));
		long start = System.nanoTime();
		try (ExecutorService pool = Executors.newFixedThreadPool(concurrency)) {
			List<Future<?>> futures = new ArrayList<>();
			for (int i = 0; i < requests; i++) {
				futures.add(pool.submit(() -> latenciesNanos.add(send(client, redirect))));
			}
			for (Future<?> f : futures) {
				f.get();
			}
		}
		double totalSeconds = (System.nanoTime() - start) / 1e9;

		List<Long> sorted = new ArrayList<>(latenciesNanos);
		Collections.sort(sorted);
		System.out.printf("code=%s requests=%d warmup=%d concurrency=%d throughput=%.0f req/s%n",
				code, sorted.size(), warmup, concurrency, sorted.size() / totalSeconds);
		System.out.printf("min=%.2f ms p50=%.2f ms p95=%.2f ms p99=%.2f ms max=%.2f ms%n",
				ms(sorted.getFirst()), ms(percentile(sorted, 50)), ms(percentile(sorted, 95)),
				ms(percentile(sorted, 99)), ms(sorted.getLast()));
	}

	private static String createLink(HttpClient client, String baseUrl) throws Exception {
		HttpRequest create = HttpRequest.newBuilder(URI.create(baseUrl + "/api/urls"))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString("{\"url\":\"https://example.com/perf?x=1\"}"))
				.build();
		HttpResponse<String> response = client.send(create, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 201) {
			throw new IllegalStateException("Create failed: " + response.statusCode() + " " + response.body());
		}
		// Avoids a JSON library: the response contains "code":"xxxxxxx".
		String body = response.body();
		int i = body.indexOf("\"code\":\"") + 8;
		return body.substring(i, body.indexOf('"', i));
	}

	private static long send(HttpClient client, HttpRequest request) {
		try {
			long t0 = System.nanoTime();
			HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
			long elapsed = System.nanoTime() - t0;
			if (response.statusCode() != 302) {
				throw new IllegalStateException("Expected 302, got " + response.statusCode());
			}
			return elapsed;
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	// Nearest-rank percentile.
	private static long percentile(List<Long> sorted, int p) {
		int rank = (int) Math.ceil(p / 100.0 * sorted.size());
		return sorted.get(Math.max(0, rank - 1));
	}

	private static double ms(long nanos) {
		return nanos / 1_000_000.0;
	}
}
