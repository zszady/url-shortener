package pl.zsz.urlshortener.exception;

public class ShortUrlExpiredException extends RuntimeException {

	public ShortUrlExpiredException(String code) {
		super("Short URL with code '" + code + "' has expired");
	}

}
