package pl.zsz.urlshortener.exception;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.context.request.ServletWebRequest;
import pl.zsz.urlshortener.controller.ShortUrlApiController;
import pl.zsz.urlshortener.dto.CreateShortUrlRequest;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

	private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

	@ParameterizedTest
	@CsvSource({"PT60S, 60", "PT59.001S, 60", "PT0.2S, 1", "PT0S, 1"})
	void shouldRoundRetryAfterUpToWholeSeconds(Duration retryAfter, long expectedSeconds) {
		ResponseEntity<ProblemDetail> response = handler.handleRateLimitExceeded(
				new RateLimitExceededException(retryAfter));

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
		assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo(String.valueOf(expectedSeconds));
	}

	@Test
	void shouldNotUseAliasDetailWhenThereAreNoFieldErrors() throws Exception {
		// A class-level constraint produces only a global ObjectError and no FieldError.
		CreateShortUrlRequest request = new CreateShortUrlRequest("https://example.com", "my-link", null);
		BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(request, "createShortUrlRequest");
		bindingResult.addError(new ObjectError("createShortUrlRequest", "Request is inconsistent"));
		MethodParameter parameter = new MethodParameter(
				ShortUrlApiController.class.getMethod("create", CreateShortUrlRequest.class), 0);

		ResponseEntity<Object> response = handler.handleMethodArgumentNotValid(
				new MethodArgumentNotValidException(parameter, bindingResult), new HttpHeaders(),
				HttpStatus.BAD_REQUEST, new ServletWebRequest(new MockHttpServletRequest()));

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
		assertThat(response.getBody()).isInstanceOfSatisfying(ProblemDetail.class,
				body -> assertThat(body.getDetail()).isEqualTo("The provided URL is invalid"));
	}

}
