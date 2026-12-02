package pl.zsz.urlshortener.exception;

import org.junit.jupiter.api.Test;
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

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

	private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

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
