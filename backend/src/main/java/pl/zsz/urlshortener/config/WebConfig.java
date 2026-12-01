package pl.zsz.urlshortener.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * CORS only for the JSON API (NFR-5). Origins come from app.cors.allowed-origins; no wildcard, no credentials.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

	private final AppProperties properties;

	public WebConfig(AppProperties properties) {
		this.properties = properties;
	}

	@Override
	public void addCorsMappings(CorsRegistry registry) {
		registry.addMapping("/api/**")
				.allowedOrigins(properties.cors().allowedOrigins().toArray(String[]::new))
				.allowedMethods("GET", "POST")
				.allowCredentials(false);
	}

}
