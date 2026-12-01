package pl.zsz.urlshortener.service;

import org.springframework.stereotype.Component;
import pl.zsz.urlshortener.config.AppProperties;
import pl.zsz.urlshortener.exception.InvalidUrlException;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

/**
 * Business rules for target URLs that depend on configuration (NFR-3, README R-2).
 * Syntax (scheme, host, length) is already checked by {@code @ValidUrl} on the request DTO.
 */
@Component
public class UrlPolicy {

	// Different spellings of the same machine; for these hosts the port decides whether it is "us".
	private static final Set<String> LOOPBACK_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");

	private final Target own;

	public UrlPolicy(AppProperties properties) {
		this.own = parse(properties.baseUrl());
		if (own == null) {
			throw new IllegalStateException("app.base-url must be an absolute URL with a host");
		}
	}

	public void check(String url) {
		Target target = url == null ? null : parse(url.trim());
		if (target == null) {
			throw new InvalidUrlException("The provided URL is invalid");
		}
		if (pointsToThisService(target)) {
			throw new InvalidUrlException("The URL must not point to this service");
		}
	}

	private boolean pointsToThisService(Target target) {
		if (own.isLoopback()) {
			return target.isLoopback() && target.port() == own.port();
		}
		return target.host().equals(own.host());
	}

	private static Target parse(String url) {
		try {
			URI uri = URI.create(url);
			String host = uri.getHost();
			if (host == null) {
				return null;
			}
			// A trailing dot denotes the same DNS name (fully qualified form), e.g. "sho.rt." == "sho.rt".
			String normalized = host.toLowerCase(Locale.ROOT).replaceAll("\\.+$", "");
			return new Target(normalized, effectivePort(uri));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static int effectivePort(URI uri) {
		if (uri.getPort() != -1) {
			return uri.getPort();
		}
		return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
	}

	private record Target(String host, int port) {

		boolean isLoopback() {
			return LOOPBACK_HOSTS.contains(host);
		}

	}

}
