package org.narxoz.handler;

import jakarta.servlet.http.HttpServletRequest;
import org.narxoz.domain.DownstreamRejected;
import org.narxoz.domain.DownstreamUnavailable;
import org.narxoz.domain.DuplicateRequest;
import org.narxoz.domain.RequestNotFound;
import org.narxoz.domain.TransitionForbidden;
import org.narxoz.domain.UsernameTaken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Comparator;
import java.util.stream.Collectors;

/**
 * The one place that knows HTTP status codes for failures.
 * Every failure body is ErrorResponse: code, message, correlationId.
 * Lab 6: the correlation id is NOT minted here; CorrelationFilter chose it and put it in MDC.
 */
@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> validation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .sorted(Comparator.comparing(FieldError::getField))
                .map(error -> words(error.getField()) + " " + error.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return error(HttpStatus.BAD_REQUEST, "VALIDATION", message, request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorResponse> badPathId(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION", ex.getName() + " must be a UUID", request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> notJson(HttpMessageNotReadableException ex, HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION", "body must be JSON", request);
    }

    @ExceptionHandler(RequestNotFound.class)
    ResponseEntity<ErrorResponse> notFound(RequestNotFound ex, HttpServletRequest request) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "purchase request not found", request);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ErrorResponse> noSuchPath(NoResourceFoundException ex, HttpServletRequest request) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "no such path", request);
    }

    @ExceptionHandler(DuplicateRequest.class)
    ResponseEntity<ErrorResponse> duplicate(DuplicateRequest ex, HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "DUPLICATE", "business key already exists", request);
    }

    @ExceptionHandler(UsernameTaken.class)
    ResponseEntity<ErrorResponse> usernameTaken(UsernameTaken ex, HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "USERNAME_TAKEN", "username already taken", request);
    }

    @ExceptionHandler(TransitionForbidden.class)
    ResponseEntity<ErrorResponse> transitionForbidden(TransitionForbidden ex, HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "TRANSITION_FORBIDDEN", ex.getMessage(), request);
    }

    /** Lab 6: the required budget call timed out, was refused, or answered 429 / 5xx. Row stays DRAFT. */
    @ExceptionHandler(DownstreamUnavailable.class)
    ResponseEntity<ErrorResponse> downstreamUnavailable(DownstreamUnavailable ex, HttpServletRequest request) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "DOWNSTREAM", "downstream unavailable", request);
    }

    /** Lab 6: the budget service answered 4xx: it rejected our request. Row stays DRAFT. */
    @ExceptionHandler(DownstreamRejected.class)
    ResponseEntity<ErrorResponse> downstreamRejected(DownstreamRejected ex, HttpServletRequest request) {
        return error(HttpStatus.UNPROCESSABLE_ENTITY, "DOWNSTREAM_REJECTED", "downstream rejected the request", request);
    }

    /** Login: unknown user and wrong password are the same answer, so names cannot be probed. */
    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ErrorResponse> badLogin(AuthenticationException ex, HttpServletRequest request) {
        return error(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "bad username or password", request);
    }

    /** @PreAuthorize fails inside the controller call, so it lands here, not in the filter. */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ErrorResponse> forbidden(AccessDeniedException ex, HttpServletRequest request) {
        return error(HttpStatus.FORBIDDEN, "FORBIDDEN", SecurityErrorHandlers.NOT_ALLOWED, request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ErrorResponse> unsupported(HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED", "content type must be application/json", request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ErrorResponse> methodNotAllowed(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, "UNSUPPORTED", "method not allowed", request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception ex, HttpServletRequest request) {
        String correlationId = CorrelationFilter.correlation();
        log.error("unexpected error", ex); // the pattern already prints correlationId=...
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("INTERNAL", "unexpected error", correlationId));
    }

    private ResponseEntity<ErrorResponse> error(HttpStatus status, String code, String message,
                                                HttpServletRequest request) {
        String correlationId = CorrelationFilter.correlation(); // the response header is set by the filter
        return ResponseEntity.status(status)
                .body(new ErrorResponse(code, message, correlationId));
    }

    /** businessKey -> "business key", so the message reads like the assignment's table. */
    static String words(String field) {
        return field.replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase();
    }
}
