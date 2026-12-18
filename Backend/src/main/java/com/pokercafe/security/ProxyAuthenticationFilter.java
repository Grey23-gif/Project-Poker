package com.pokercafe.security;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class ProxyAuthenticationFilter extends OncePerRequestFilter {
    private final boolean enabled;
    private final byte[] secret;
    private final Clock clock;

    public ProxyAuthenticationFilter(@Value("${app.proxy.enabled:false}") boolean enabled,
            @Value("${app.proxy.secret:}") String secret, Clock clock) {
        if (enabled && secret.length()<32) throw new IllegalArgumentException("Proxy signing key must contain at least 32 characters");
        this.enabled=enabled;
        this.secret=secret.getBytes(StandardCharsets.UTF_8);
        this.clock=clock;
    }

    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,
            FilterChain chain) throws IOException,ServletException {
        // Cloud Run startup/liveness probes do not pass through Pages.
        if (!enabled || (request.getMethod().equals("GET") && request.getRequestURI().equals("/actuator/health"))) {
            chain.doFilter(request,response);
            return;
        }
        String peer=verifiedPeer(request);
        if(peer==null) {
            response.setStatus(403);
            response.setContentType("application/json");
            response.getWriter().write("{\"code\":\"PROXY_REQUIRED\",\"message\":\"Verified proxy required\"}");
            return;
        }
        chain.doFilter(new HttpServletRequestWrapper(request) {
            @Override public String getRemoteAddr() {return peer;}
            @Override public String getRemoteHost() {return peer;}
        },response);
    }

    private String verifiedPeer(HttpServletRequest request) {
        try {
            String timestamp=request.getHeader("X-PJ-Proxy-Timestamp");
            String ip=request.getHeader("X-PJ-Client-IP");
            String signature=request.getHeader("X-PJ-Proxy-Signature");
            if(timestamp==null || ip==null || signature==null || !ip.matches("[0-9a-fA-F:.]{3,45}") ||
                    !signature.matches("[0-9a-f]{64}")) return null;
            long sent=Long.parseLong(timestamp);
            if(sent<clock.instant().getEpochSecond()-30 || sent>clock.instant().getEpochSecond()+30) return null;
            String path=request.getRequestURI()+(request.getQueryString()==null?"":"?"+request.getQueryString());
            String payload=String.join("\n",timestamp,request.getMethod(),path,ip);
            Mac mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret,"HmacSHA256"));
            if(!MessageDigest.isEqual(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)),
                    HexFormat.of().parseHex(signature))) return null;
            return InetAddress.getByName(ip).getHostAddress();
        } catch(Exception invalid) {return null;}
    }
}
