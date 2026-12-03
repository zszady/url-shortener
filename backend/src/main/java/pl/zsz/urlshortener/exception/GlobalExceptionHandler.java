package pl.zsz.urlshortener.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(ShortUrlNotFoundException.class)
	ProblemDetail handleNotFound(ShortUrlNotFoundException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
	}

	@ExceptionHandler(ShortUrlExpiredException.class)
	ProblemDetail handleExpired(ShortUrlExpiredException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.GONE, "Short URL has expired");
	}

	@ExceptionHandler(InvalidExpirationException.class)
	ProblemDetail handleInvalidExpiration(InvalidExpirationException e) {
		ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
				"The provided expiration date is invalid");
		// Same "errors" shape as bean validation failures, so clients can attach the message to the date field.
		body.setProperty("errors", List.of(Map.of("field", "expiresAt", "message", e.getMessage())));
		return body;
	}

	@ExceptionHandler(InvalidUrlException.class)
	ProblemDetail handleInvalidUrl(InvalidUrlException e) {
		// Messages of InvalidUrlException are fixed texts and never contain the submitted URL.
		log.warn("Rejected URL by policy: {}", e.getMessage());
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
	}

	@ExceptionHandler(ReservedAliasException.class)
	ProblemDetail handleReservedAlias(ReservedAliasException e) {
		log.warn("Rejected reserved alias: {}", e.getMessage());
		ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "This alias is reserved");
		// Same "errors" shape as bean validation failures, so clients can attach the message to the alias field.
		body.setProperty("errors", List.of(Map.of("field", "alias", "message", "This alias is reserved")));
		return body;
	}

	@ExceptionHandler(AliasAlreadyExistsException.class)
	ProblemDetail handleAliasAlreadyExists(AliasAlreadyExistsException e) {
		log.warn("Rejected taken alias: {}", e.getMessage());
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Alias is already taken");
	}

	@ExceptionHandler(CodeGenerationException.class)
	ProblemDetail handleCodeGeneration(CodeGenerationException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
				"Could not generate a unique code, please try again");
	}

	@ExceptionHandler(RateLimitExceededException.class)
	ResponseEntity<ProblemDetail> handleRateLimitExceeded(RateLimitExceededException e) {
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
				.header(HttpHeaders.RETRY_AFTER, String.valueOf(toWholeSecondsRoundedUp(e.getRetryAfter())))
				.body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
						"Too many requests, please try again later"));
	}

	// Retry-After takes whole seconds; rounding down could tell the client to retry while still blocked.
	static long toWholeSecondsRoundedUp(Duration duration) {
		long seconds = duration.toSeconds() + (duration.toNanosPart() > 0 ? 1 : 0);
		return Math.max(1, seconds);
	}

	@ExceptionHandler(Exception.class)
	ProblemDetail handleUnexpected(Exception e) {
		log.error("Unexpected error", e);
		return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
	}

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
				.map(error -> Map.of("field", error.getField(), "message", String.valueOf(error.getDefaultMessage())))
				.sorted(Comparator.comparing((Map<String, String> error) -> error.get("field"))
						.thenComparing(error -> error.get("message")))
				.toList();
		// Field names and constraint codes only: rejected values and messages could echo the submitted URL.
		log.warn("Request validation failed: {}", ex.getBindingResult().getFieldErrors().stream()
				.map(error -> error.getField() + ":" + error.getCode())
				.sorted()
				.toList());
		// One field can fail several constraints in random order, so detail is fixed and the specifics go to "errors".
		List<FieldError> fieldErrors = ex.getBindingResult().getFieldErrors();
		String detail = switch (onlyInvalidField(fieldErrors)) {
			case "alias" -> "The provided alias is invalid";
			case "expiresAt" -> "The provided expiration date is invalid";
			default -> "The provided URL is invalid";
		};
		ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
		body.setProperty("errors", errors);
		return handleExceptionInternal(ex, body, headers, HttpStatus.BAD_REQUEST, request);
	}

	// Name of the field when every error concerns that one field; empty otherwise (also when there are no field errors).
	private static String onlyInvalidField(List<FieldError> fieldErrors) {
		List<String> fields = fieldErrors.stream().map(FieldError::getField).distinct().toList();
		return fields.size() == 1 ? fields.getFirst() : "";
	}

	@Override
	protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		// The parser message may quote fragments of the body, so it is not logged.
		log.warn("Malformed request body");
		ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Malformed request body");
		return handleExceptionInternal(ex, body, headers, HttpStatus.BAD_REQUEST, request);
	}

}
