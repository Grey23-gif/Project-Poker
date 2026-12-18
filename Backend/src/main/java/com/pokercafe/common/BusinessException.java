package com.pokercafe.common;

import org.springframework.http.HttpStatus;

public class BusinessException extends RuntimeException {
    final HttpStatus status;
    final ErrorCode code;

    public BusinessException(String message) {
        this(HttpStatus.UNPROCESSABLE_ENTITY, ErrorCode.BUSINESS_RULE, message);
    }

    protected BusinessException(HttpStatus status, ErrorCode code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
}
