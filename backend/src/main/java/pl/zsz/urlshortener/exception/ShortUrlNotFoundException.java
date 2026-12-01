package pl.zsz.urlshortener.exception;

public class ShortUrlNotFoundException extends RuntimeException {

	public ShortUrlNotFoundException(String code) {
		super("Short URL with code '" + code + "' not found");
	}

}
