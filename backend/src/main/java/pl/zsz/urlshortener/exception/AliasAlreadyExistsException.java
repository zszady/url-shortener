package pl.zsz.urlshortener.exception;

public class AliasAlreadyExistsException extends RuntimeException {

	public AliasAlreadyExistsException(String alias) {
		super("Alias '" + alias + "' is already taken");
	}

}
