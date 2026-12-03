package pl.zsz.urlshortener.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pl.zsz.urlshortener.config.AppProperties;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RandomBase62CodeGeneratorTest {

	private static final String BASE62_PATTERN = "[a-zA-Z0-9]+";

	@Test
	void shouldGenerateSevenBase62CharactersInEveryDraw() {
		// given
		CodeGenerator generator = generatorWithLength(7);

		// when / then
		for (int i = 0; i < 10_000; i++) {
			String code = generator.generate();
			assertThat(code).hasSize(7).matches(BASE62_PATTERN);
		}
	}

	@Test
	void shouldEventuallyUseEveryCharacterOfTheAlphabet() {
		// given
		CodeGenerator generator = generatorWithLength(7);
		Set<Character> seen = new HashSet<>();

		// when
		for (int i = 0; i < 10_000; i++) {
			generator.generate().chars().forEach(c -> seen.add((char) c));
		}

		// then: 70 000 draws from 62 characters, a missing one would mean a broken alphabet
		assertThat(seen).hasSize(62);
	}

	@Test
	void shouldNotRepeatCodesInSmallSample() {
		// given
		CodeGenerator generator = generatorWithLength(7);
		Set<String> codes = new HashSet<>();

		// when
		for (int i = 0; i < 1_000; i++) {
			codes.add(generator.generate());
		}

		// then
		assertThat(codes).hasSize(1_000);
	}

	@ParameterizedTest
	@ValueSource(ints = {3, 10, 30})
	void shouldRespectConfiguredLength(int length) {
		// given
		CodeGenerator generator = generatorWithLength(length);

		// when
		String code = generator.generate();

		// then
		assertThat(code).hasSize(length).matches(BASE62_PATTERN);
	}

	private static CodeGenerator generatorWithLength(int length) {
		AppProperties properties = new AppProperties(
				"http://localhost:8080",
				new AppProperties.Code(length),
				new AppProperties.Cors(List.of("http://localhost:5173")),
				new AppProperties.Alias(List.of()),
				new AppProperties.RateLimit(30, Duration.ofMinutes(1)));
		return new RandomBase62CodeGenerator(properties);
	}

}
