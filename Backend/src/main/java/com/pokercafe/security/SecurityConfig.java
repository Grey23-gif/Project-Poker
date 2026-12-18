package com.pokercafe.security;

import tools.jackson.databind.ObjectMapper;
import com.pokercafe.common.*;
import com.pokercafe.user.Accounts;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.core.env.*;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.*;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.cors.*;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }
    @Bean AuthenticationManager authenticationManager(Accounts accounts, PasswordEncoder encoder) {
        var provider=new DaoAuthenticationProvider(accounts);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    @Bean CookieCsrfTokenRepository csrfRepository(CookiePolicy cookies) {
        var csrf=new CookieCsrfTokenRepository();
        csrf.setCookieName(cookies.secure() ? "__Host-poker-csrf" : "poker-csrf");
        csrf.setCookieCustomizer(c -> c.path("/").httpOnly(true).secure(cookies.secure()).sameSite(cookies.sameSite()));
        return csrf;
    }

    @Bean SecurityFilterChain security(HttpSecurity http, Environment env, ObjectMapper mapper,
            CorsConfigurationSource corsSource, CookieCsrfTokenRepository csrf, AccessTokens tokens, JdbcTemplate db) throws Exception {
        Set<String> cookieRoutes=Set.of("/api/v1/auth/login","/api/v1/auth/refresh","/api/v1/auth/logout");
        var paths=org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher.withDefaults();
        var cookiePosts=new org.springframework.security.web.util.matcher.OrRequestMatcher(cookieRoutes.stream()
                .<org.springframework.security.web.util.matcher.RequestMatcher>map(path -> paths.matcher(HttpMethod.POST,path)).toList());
        return http.cors(c -> c.configurationSource(corsSource))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(c -> c.disable()).logout(c -> c.disable())
                // Bearer authentication happens on every request. Reset the CSRF cookie at interactive login/logout only.
                .csrf(c -> c.csrfTokenRepository(csrf).requireCsrfProtectionMatcher(cookiePosts)
                        .sessionAuthenticationStrategy(new org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy()))
                .authorizeHttpRequests(a -> {
                    a.requestMatchers(HttpMethod.GET,"/actuator/health","/api/v1/auth/csrf").permitAll();
                    if (env.acceptsProfiles(Profiles.of("(dev | test) & !prod"))) {
                        a.requestMatchers(HttpMethod.GET,"/swagger-ui.html","/swagger-ui/**","/v3/api-docs","/v3/api-docs/**").permitAll();
                    }
                    a.requestMatchers(HttpMethod.POST,cookieRoutes.toArray(String[]::new)).permitAll();
                    a.requestMatchers("/api/v1/auth/me","/api/v1/auth/change-password","/api/v1/auth/logout-all",
                            "/api/v1/roles","/api/v1/roles/*/permissions","/api/v1/permissions",
                            "/api/v1/users/*/role","/api/v1/users/*/status","/api/v1/users/*/password-reset").authenticated();
                    a.requestMatchers("/api/v1/users","/api/v1/users/*","/api/v1/users/me/profile","/api/v1/players","/api/v1/players/*","/api/v1/categories","/api/v1/categories/*","/api/v1/products","/api/v1/products/*","/api/v1/inventory","/api/v1/inventory/*","/api/v1/tables","/api/v1/tables/*").authenticated();
                    a.requestMatchers("/api/v1/shift-templates","/api/v1/shifts","/api/v1/shifts/**","/api/v1/orders","/api/v1/orders/**","/api/v1/payments","/api/v1/payments/**","/api/v1/tables/*/assignments","/api/v1/assignments/**").authenticated();
                    a.requestMatchers("/api/v1/tournament-templates","/api/v1/tournament-templates/**","/api/v1/tournaments","/api/v1/tournaments/**","/api/v1/point-requests","/api/v1/point-requests/**","/api/v1/point-transactions","/api/v1/me/point-transactions","/api/v1/players/*/points","/api/v1/players/*/tournaments","/api/v1/leaderboard","/api/v1/leaderboard/**").authenticated();
                    a.requestMatchers("/api/v1/dashboard","/api/v1/dashboard/**","/api/v1/reports","/api/v1/reports/**").authenticated();
                    a.anyRequest().denyAll();
                })
                .oauth2ResourceServer(o -> o.jwt(j -> j.decoder(tokens.decoder).jwtAuthenticationConverter(jwt -> {
                    UUID user=UUID.fromString(jwt.getSubject()), session=UUID.fromString(jwt.getClaimAsString("sid"));
                    var grants=db.queryForList("""
                            SELECT 'ROLE_' || u.role_code FROM users u JOIN auth_sessions s ON s.user_id=u.id
                            WHERE u.id=? AND s.id=? AND u.active AND s.revoked_at IS NULL AND s.expires_at>now()
                            UNION ALL
                            SELECT p.permission_code FROM users u JOIN role_permissions p ON p.role_code=u.role_code
                            WHERE u.id=?
                            """,String.class,user,session,user);
                    if (grants.stream().noneMatch(code -> code.startsWith("ROLE_")))
                        throw new InvalidBearerTokenException("Inactive session");
                    return new JwtAuthenticationToken(jwt,grants.stream().map(SimpleGrantedAuthority::new).toList());
                })).authenticationEntryPoint((q,r,e)->error(q,r,mapper,401)))
                .exceptionHandling(e -> e.authenticationEntryPoint((q,r,ex) -> {
                    String path=q.getRequestURI().substring(q.getContextPath().length());
                    boolean protectedApi=path.matches("/api/v1/(auth/(me|change-password|logout-all)|roles(/[^/]+/permissions)?|permissions|users/[^/]+/(role|status|password-reset))");
                    boolean coreApi=path.matches("/api/v1/(users|players|categories|products|inventory|tables)(/.*)?");
                    boolean posApi=path.matches("/api/v1/(shift-templates|shifts|orders|payments|assignments)(/.*)?");
                    boolean phase5Api=path.matches("/api/v1/(tournament-templates|tournaments|point-requests|point-transactions|me/point-transactions|leaderboard)(/.*)?");
                    boolean reportApi=path.matches("/api/v1/(dashboard|reports)(/.*)?");
                    error(q,r,mapper,(protectedApi || coreApi || posApi || phase5Api || reportApi) ? 401 : 403);
                }).accessDeniedHandler((q,r,ex)->error(q,r,mapper,403))).build();
    }

    private void error(HttpServletRequest req,HttpServletResponse res,ObjectMapper mapper,int status) throws IOException {
        res.setStatus(status);
        if (status==401) res.setHeader("WWW-Authenticate","Bearer");
        res.setContentType("application/json");
        mapper.writeValue(res.getOutputStream(),new ApiError(Instant.now(),status,
                status==401 ? ErrorCode.UNAUTHENTICATED : ErrorCode.FORBIDDEN,
                status==401 ? "Authentication required" : "Forbidden",(String)req.getAttribute("requestId"),Map.of()));
    }

    @Bean CorsConfigurationSource corsSource(@Value("${app.cors-origins}") List<String> origins) {
        var config=new CorsConfiguration();
        config.setAllowedOrigins(origins.stream().map(String::strip).filter(s->!s.isBlank()).toList());
        config.setAllowCredentials(true);
        config.validateAllowCredentials();
        config.setAllowedMethods(List.of("GET","POST","PUT","PATCH","DELETE"));
        config.setAllowedHeaders(List.of("Content-Type","Authorization","X-Request-ID","Idempotency-Key","If-Match","X-XSRF-TOKEN"));
        config.setExposedHeaders(List.of("X-Request-ID","ETag","Content-Disposition"));
        var source=new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/**",config);
        return source;
    }
}
