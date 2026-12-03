package pl.zsz.urlshortener.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * CORS only for the JSON API (NFR-5). Origins come from app.cors.allowed-origins; no wildcard, no credentials.
 * Rate limiting (NFR-4) only for the link creation endpoint; redirects and details stay unlimited.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

	private final AppProperties properties;
	private final RateLimitInterceptor rateLimitInterceptor;

	public WebConfig(AppProperties properties, RateLimitInterceptor rateLimitInterceptor) {
		this.properties = properties;
		this.rateLimitInterceptor = rateLimitInterceptor;
	}

	@Override
	public void addCorsMappings(CorsRegistry registry) {
		registry.addMapping("/api/**")
				.allowedOrigins(properties.cors().allowedOrigins().toArray(String[]::new))
				.allowedMethods("GET", "POST")
				// Not a CORS-safelisted header: without this, browser JS cannot read it on a 429 response.
				.exposedHeaders(HttpHeaders.RETRY_AFTER)
				.allowCredentials(false);
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		// The interceptor itself skips methods other than POST (e.g. CORS preflight OPTIONS).
		registry.addInterceptor(rateLimitInterceptor).addPathPatterns("/api/urls");
	}

}
