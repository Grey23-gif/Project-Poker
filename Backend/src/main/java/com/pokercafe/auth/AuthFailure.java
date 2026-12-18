package com.pokercafe.auth;

import com.pokercafe.common.*;
import org.springframework.http.HttpStatus;

public class AuthFailure extends BusinessException {
    public AuthFailure() { super(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHENTICATED, "Invalid credentials or session"); }

    public static class Limited extends BusinessException {
        public Limited() { super(HttpStatus.TOO_MANY_REQUESTS, ErrorCode.RATE_LIMITED, "Too many attempts"); }
    }
}
