package com.pokercafe;

import com.pokercafe.security.ProxyAuthenticationFilter;
import java.time.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import static org.junit.jupiter.api.Assertions.*;

class ProxyAuthenticationTest {
    private final String secret=UUID.randomUUID().toString();
    private final Clock clock=Clock.fixed(Instant.parse("2026-11-28T00:00:00Z"),ZoneOffset.UTC);

    private MockHttpServletRequest signed(String ip,String time) throws Exception {
        var request=new MockHttpServletRequest("POST","/api/v1/auth/login");
        request.setRemoteAddr("10.0.0.1");
        request.addHeader("X-Forwarded-For","192.0.2.99");
        request.addHeader("X-PJ-Proxy-Timestamp",time);
        request.addHeader("X-PJ-Client-IP",ip);
        var mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        request.addHeader("X-PJ-Proxy-Signature",HexFormat.of().formatHex(mac.doFinal(
                String.join("\n",time,"POST","/api/v1/auth/login",ip).getBytes(StandardCharsets.UTF_8))));
        return request;
    }

    @Test void verifiedAddressOverridesOnlyTheConnectionAddress() throws Exception {
        var seen=new AtomicReference<String>();
        var request=signed("203.0.113.7",String.valueOf(clock.instant().getEpochSecond()));
        new ProxyAuthenticationFilter(true,secret,clock).doFilter(request,new MockHttpServletResponse(),
                (req,res)->seen.set(req.getRemoteAddr()));
        assertEquals("203.0.113.7",seen.get());
    }

    @Test void directStaleAndTamperedRequestsAreDenied() throws Exception {
        var filter=new ProxyAuthenticationFilter(true,secret,clock);
        for (var request:List.of(new MockHttpServletRequest("GET","/api/v1/users"),
                signed("203.0.113.7",String.valueOf(clock.instant().getEpochSecond()-31)))) {
            var response=new MockHttpServletResponse();
            filter.doFilter(request,response,(req,res)->fail("Must reject"));
            assertEquals(403,response.getStatus());
        }
        var changed=signed("203.0.113.7",String.valueOf(clock.instant().getEpochSecond()));
        changed.setRequestURI("/api/v1/users");
        var response=new MockHttpServletResponse();
        filter.doFilter(changed,response,(req,res)->fail("Must reject changed path"));
        assertEquals(403,response.getStatus());
    }

    @Test void healthProbeAndKeyValidation() throws Exception {
        assertThrows(IllegalArgumentException.class,()->new ProxyAuthenticationFilter(true,"",clock));
        var response=new MockHttpServletResponse();
        new ProxyAuthenticationFilter(true,secret,clock).doFilter(new MockHttpServletRequest("GET","/actuator/health"),
                response,(req,res)->res.getWriter().write("UP"));
        assertEquals("UP",response.getContentAsString());
    }
}
