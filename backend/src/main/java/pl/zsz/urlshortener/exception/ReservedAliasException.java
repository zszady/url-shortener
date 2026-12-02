package pl.zsz.urlshortener.exception;

public class ReservedAliasException extends RuntimeException {

	public ReservedAliasException(String alias) {
		super("Alias '" + alias + "' is reserved");
	}

}
