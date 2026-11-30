package pl.zsz.urlshortener.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import pl.zsz.urlshortener.TestcontainersConfiguration;
import pl.zsz.urlshortener.config.AppProperties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks the wiring with the real application.yml: the generator is injected through its interface
 * and reads the code length from {@link AppProperties}.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class CodeGeneratorIntegrationTest {

	@Autowired
	private CodeGenerator codeGenerator;

	@Autowired
	private AppProperties appProperties;

	@Test
	void shouldInjectRandomBase62GeneratorThroughInterface() {
		assertThat(codeGenerator).isInstanceOf(RandomBase62CodeGenerator.class);
	}

	@Test
	void shouldGenerateSevenCharacterCodeWithDefaultConfiguration() {
		assertThat(appProperties.code().length()).isEqualTo(7);
		assertThat(codeGenerator.generate()).hasSize(7).matches("[a-zA-Z0-9]{7}");
	}

}
