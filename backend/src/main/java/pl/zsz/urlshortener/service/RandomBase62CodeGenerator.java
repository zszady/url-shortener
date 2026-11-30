package pl.zsz.urlshortener.service;

import org.springframework.stereotype.Component;
import pl.zsz.urlshortener.config.AppProperties;

import java.security.SecureRandom;

@Component
public class RandomBase62CodeGenerator implements CodeGenerator {

	private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";

	// SecureRandom makes codes unpredictable, so nobody can enumerate other users' links.
	private final SecureRandom random = new SecureRandom();
	private final int length;

	public RandomBase62CodeGenerator(AppProperties properties) {
		this.length = properties.code().length();
	}

	@Override
	public String generate() {
		StringBuilder code = new StringBuilder(length);
		for (int i = 0; i < length; i++) {
			code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
		}
		return code.toString();
	}

}
