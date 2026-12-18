package com.pokercafe.common;

import java.time.Instant;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    private ApiError error(int status, ErrorCode code, String message, Map<String,String> fields, WebRequest request) {
        return new ApiError(Instant.now(), status, code, message,
                (String) request.getAttribute("requestId", WebRequest.SCOPE_REQUEST), fields);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                              HttpStatusCode status, WebRequest request) {
        Map<String,String> fields = new LinkedHashMap<>();
        ErrorCode code = status.value() == 404 ? ErrorCode.NOT_FOUND : ErrorCode.INVALID_REQUEST;
        if (ex instanceof MethodArgumentNotValidException invalid) {
            code = ErrorCode.VALIDATION_FAILED;
            invalid.getBindingResult().getFieldErrors().forEach(e -> fields.putIfAbsent(e.getField(), e.getDefaultMessage()));
        }
        return new ResponseEntity<>(error(status.value(), code, "Request could not be processed", fields, request), headers, status);
    }

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<ApiError> business(BusinessException ex, WebRequest request) {
        return ResponseEntity.status(ex.status).body(error(ex.status.value(), ex.code, ex.getMessage(), Map.of(), request));
    }

    @ExceptionHandler({DataIntegrityViolationException.class, OptimisticLockingFailureException.class})
    ResponseEntity<ApiError> conflict(WebRequest request) {
        return ResponseEntity.status(409).body(error(409, ErrorCode.CONFLICT, "Conflicting state", Map.of(), request));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected(Exception ex, WebRequest request) {
        LoggerFactory.getLogger(getClass()).error("Unhandled request failure", ex);
        return ResponseEntity.internalServerError().body(error(500, ErrorCode.INTERNAL_ERROR, "Internal error", Map.of(), request));
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    ResponseEntity<ApiError> denied(WebRequest request) {
        return ResponseEntity.status(403).body(error(403, ErrorCode.FORBIDDEN, "Forbidden", Map.of(), request));
    }
}
