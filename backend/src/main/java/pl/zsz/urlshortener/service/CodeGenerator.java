package pl.zsz.urlshortener.service;

/**
 * Generates candidate short codes. Uniqueness is not guaranteed here: the caller checks the database
 * and retries on collision.
 */
public interface CodeGenerator {

	String generate();

}
