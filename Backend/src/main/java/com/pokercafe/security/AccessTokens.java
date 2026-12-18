package com.pokercafe.security;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import java.time.*;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.core.*;
import org.springframework.stereotype.Component;

@Component
public class AccessTokens {
    private final MACSigner signer;
    private final String issuer, audience;
    private final Duration ttl;
    public final JwtDecoder decoder;

    public AccessTokens(@Value("${jwt.secret:${JWT_SECRET}}") String secret,
                        @Value("${JWT_ISSUER:pj-poker}") String issuer,
                        @Value("${JWT_AUDIENCE:pj-poker-api}") String audience,
                        @Value("${JWT_TTL:PT15M}") Duration ttl) throws JOSEException {
        this.issuer = issuer;
        this.audience = audience;
        this.ttl = ttl;
        if (ttl.isNegative() || ttl.isZero() || ttl.compareTo(Duration.ofDays(1)) > 0)
            throw new IllegalArgumentException("Invalid access token TTL");
        byte[] key = Base64.getDecoder().decode(secret);
        signer = new MACSigner(key);
        var nimbus = NimbusJwtDecoder.withSecretKey(new SecretKeySpec(key,"HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256).build();
        nimbus.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(Duration.ZERO),
                new JwtIssuerValidator(issuer), jwt -> valid(jwt) ? OAuth2TokenValidatorResult.success() :
                OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"))));
        decoder = nimbus;
    }

    private boolean valid(Jwt jwt) {
        try {
            UUID.fromString(jwt.getSubject());
            UUID.fromString(jwt.getClaimAsString("sid"));
            return jwt.getAudience() != null && jwt.getAudience().contains(audience)
                    && "access".equals(jwt.getClaimAsString("token_use")) && jwt.getExpiresAt() != null
                    && jwt.getIssuedAt() != null && !jwt.getIssuedAt().isAfter(Instant.now().plusSeconds(30));
        } catch (IllegalArgumentException | NullPointerException e) { return false; }
    }

    public record Access(String accessToken, String tokenType, long expiresIn) {
        @Override public String toString() { return "Access[redacted]"; }
    }

    public Access issue(UUID user, UUID session) {
        Instant now = Instant.now();
        var claims = new JWTClaimsSet.Builder().subject(user.toString()).issuer(issuer).audience(audience)
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plus(ttl))).jwtID(UUID.randomUUID().toString())
                .claim("sid",session.toString()).claim("token_use","access").build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(),claims);
        try { jwt.sign(signer); } catch (JOSEException e) { throw new IllegalStateException("Access token signing failed",e); }
        return new Access(jwt.serialize(),"Bearer",ttl.toSeconds());
    }
}
