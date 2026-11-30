package pl.zsz.urlshortener;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Shared PostgreSQL container for tests. Import it with {@code @Import(TestcontainersConfiguration.class)}.
 * Spring caches the test context, so test classes with the same configuration reuse one container.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		// Same major version as docker-compose.yml, so tests run against the database we use locally.
		return new PostgreSQLContainer(DockerImageName.parse("postgres:16"));
	}

}
