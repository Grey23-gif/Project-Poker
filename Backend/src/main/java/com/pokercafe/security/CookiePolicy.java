package com.pokercafe.security;

import java.time.Duration;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class CookiePolicy {
    private final boolean secure;
    private final String sameSite;
    public CookiePolicy(Environment env,@Value("${COOKIE_SECURE:true}") boolean secure,
                        @Value("${COOKIE_SAMESITE:Lax}") String sameSite) {
        boolean local=env.acceptsProfiles(Profiles.of("(dev | test) & !prod"));
        if (!Set.of("Strict","Lax","None").contains(sameSite) || (!secure && (!local || sameSite.equals("None"))))
            throw new IllegalArgumentException("Invalid cookie security policy");
        this.secure=secure; this.sameSite=sameSite;
    }
    public boolean secure() { return secure; }
    public String sameSite() { return sameSite; }
    public String name() { return secure ? "__Host-poker-refresh" : "poker-refresh"; }
    public ResponseCookie cookie(String raw, Duration ttl) {
        return ResponseCookie.from(name(),raw).path("/").httpOnly(true).secure(secure).sameSite(sameSite).maxAge(ttl).build();
    }
}
