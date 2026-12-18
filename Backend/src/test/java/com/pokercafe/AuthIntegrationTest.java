package com.pokercafe;

import tools.jackson.databind.*;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import com.pokercafe.auth.AdminBootstrap;
import jakarta.servlet.http.Cookie;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.springframework.context.annotation.Import(AuthIntegrationTest.ClockConfig.class)
class AuthIntegrationTest implements CoreApiCases, Phase4Cases, Phase5Cases, Phase6Cases {
    @org.springframework.boot.test.context.TestConfiguration
    static class ClockConfig {
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    public AuthIntegrationTest fixture() { return this; }
    static final String BASE="/api/v1", AUTH=BASE+"/auth";
    static final String ADMIN="bootstrap-test", PASS=UUID.randomUUID().toString();
    static final byte[] KEY=new byte[32];
    static final PostgreSQLContainer POSTGRES=new PostgreSQLContainer("postgres:17-alpine");

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry r) {
        new SecureRandom().nextBytes(KEY);
        POSTGRES.start();
        r.add("spring.datasource.url",POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username",POSTGRES::getUsername);
        r.add("spring.datasource.password",POSTGRES::getPassword);
        r.add("jwt.secret",()->Base64.getEncoder().encodeToString(KEY));
        r.add("bootstrap.enabled",()->true);
        r.add("BOOTSTRAP_USERNAME",()->ADMIN);
        r.add("BOOTSTRAP_PASSWORD",()->PASS);
        r.add("BOOTSTRAP_EMAIL",()->"bootstrap@example.invalid");
        r.add("app.cors-origins",()->"https://cafe.example");
    }
    @AfterAll static void stop() { POSTGRES.stop(); }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder encoder;
    @Autowired AdminBootstrap bootstrap;
    @Autowired MutableClock testClock;
    record LoginResult(String access,Cookie refresh) {}
    Cookie csrfCookie;
    String csrfHeader;
    String member, cashier;

    @BeforeEach void fixtures() throws Exception {
        // This database is private to the disposable container above.
        db.update("DELETE FROM login_limits");
        member=create("PLAYER"); cashier=create("CASHIER");
        var response=mvc.perform(get(AUTH+"/csrf")).andExpect(status().isOk()).andReturn().getResponse();
        csrfCookie=response.getCookie("__Host-poker-csrf");
        csrfHeader=json.readTree(response.getContentAsByteArray()).get("token").asText();
    }
    String create(String role) {
        String name=UUID.randomUUID().toString();
        db.update("INSERT INTO users(username,password_hash,full_name,email,phone,role_code) VALUES (?,?,?,?,'',?)",
                name,encoder.encode(PASS),name,name+"@example.invalid",role);
        return name;
    }
    MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder req,Object value) throws Exception {
        return req.contentType("application/json").content(json.writeValueAsBytes(value));
    }
    MockHttpServletRequestBuilder cookiePost(String path,Cookie... cookies) {
        var req=post(AUTH+path).cookie(csrfCookie).header("X-XSRF-TOKEN",csrfHeader);
        if(cookies.length>0) req.cookie(cookies);
        return req;
    }
    MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder req,String access) {
        return req.header("Authorization","Bearer "+access);
    }
    ResultActions attempt(String name,String password) throws Exception {
        return mvc.perform(body(cookiePost("/login"),Map.of("username",name,"password",password)));
    }
    LoginResult issued(ResultActions action) throws Exception {
        var response=action.andExpect(status().isOk()).andReturn().getResponse();
        return new LoginResult(json.readTree(response.getContentAsByteArray()).get("accessToken").asText(),
                response.getCookie("__Host-poker-refresh"));
    }
    LoginResult login(String name) throws Exception { return issued(attempt(name,PASS)); }
    UUID id(String name) { return db.queryForObject("SELECT id FROM users WHERE username=?",UUID.class,name); }
    void noAccess(LoginResult login) throws Exception {
        mvc.perform(bearer(get(AUTH+"/me"),login.access)).andExpect(status().isUnauthorized());
    }
    int count(String action) {
        return db.queryForObject("SELECT count(*) FROM audit_logs WHERE action=?",Integer.class,action);
    }

    @Test void bootstrapIsIdempotentAndPasswordsAreHashed() {
        String hash=db.queryForObject("SELECT password_hash FROM users WHERE username=?",String.class,ADMIN);
        bootstrap.run(null);
        assertNotEquals(PASS,hash); assertTrue(encoder.matches(PASS,hash));
        assertEquals(hash,db.queryForObject("SELECT password_hash FROM users WHERE username=?",String.class,ADMIN));
        assertEquals(1,count("ADMIN_BOOTSTRAPPED"));
    }
    @Test void invalidCredentialsAndLockedAccountHaveSamePublicError() throws Exception {
        db.update("UPDATE users SET active=false WHERE username=?",member);
        int before=count("LOGIN_FAILURE");
        for(String name:List.of(member,cashier,"missing-"+member)) {
            attempt(name,name.equals(cashier) ? UUID.randomUUID().toString() : PASS)
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
        assertEquals(before+3,count("LOGIN_FAILURE"));
    }
    @Test void sessionGrantsUseAuthoritativeIdentity() throws Exception {
        for (String name:List.of(member,cashier,ADMIN)) {
            var session=login(name);
            mvc.perform(bearer(get(AUTH+"/me"),session.access)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id(name).toString())).andExpect(jsonPath("$.passwordHash").doesNotExist());
            int expected=name.equals(ADMIN)?200:403;
            for (String path:List.of("/roles","/permissions","/roles/PLAYER/permissions"))
                mvc.perform(bearer(get(BASE+path),session.access)).andExpect(status().is(expected));
            if (!name.equals(ADMIN)) {
                mvc.perform(body(bearer(put(BASE+"/users/"+id(name)+"/role"),session.access),Map.of("role","ADMIN")))
                        .andExpect(status().isForbidden());
                mvc.perform(body(bearer(post(BASE+"/users/"+id(ADMIN)+"/password-reset"),session.access),Map.of("newPassword",PASS)))
                        .andExpect(status().isForbidden());
            }
        }
        mvc.perform(get(AUTH+"/me")).andExpect(status().isUnauthorized());
    }
    @Test void permissionChangeResolvesOnExistingBearer() throws Exception {
        var player=login(member); var admin=login(ADMIN);
        try {
            mvc.perform(body(bearer(put(BASE+"/roles/PLAYER/permissions"),admin.access),Map.of("permissions",List.of("TOUR_VIEW"))))
                    .andExpect(status().isNoContent());
            mvc.perform(bearer(get(AUTH+"/me"),player.access)).andExpect(jsonPath("$.permissions.length()").value(1))
                    .andExpect(jsonPath("$.permissions[0]").value("TOUR_VIEW"));
        } finally {
            mvc.perform(body(bearer(put(BASE+"/roles/PLAYER/permissions"),admin.access),Map.of("permissions",List.of("POINT_VIEW","TOUR_VIEW"))))
                    .andExpect(status().isNoContent());
        }
    }
    @Test void adminAssignmentLockUnlockAndLastAdminProtection() throws Exception {
        var admin=login(ADMIN); var player=login(member);
        String path=BASE+"/users/"+id(member);
        mvc.perform(body(bearer(put(path+"/role"),admin.access),Map.of("role","CASHIER"))).andExpect(status().isNoContent());
        noAccess(player);
        assertEquals("CASHIER",db.queryForObject("SELECT role_code FROM users WHERE id=?",String.class,id(member)));
        var changed=login(member);
        mvc.perform(body(bearer(put(path+"/status"),admin.access),Map.of("active",false))).andExpect(status().isNoContent());
        noAccess(changed);
        attempt(member,PASS).andExpect(status().isUnauthorized());
        mvc.perform(body(bearer(put(path+"/status"),admin.access),Map.of("active",true))).andExpect(status().isNoContent());
        login(member);
        mvc.perform(body(bearer(put(BASE+"/users/"+id(ADMIN)+"/status"),admin.access),Map.of("active",false))).andExpect(status().isConflict());
        mvc.perform(body(bearer(put(BASE+"/users/"+id(ADMIN)+"/role"),admin.access),Map.of("role","PLAYER"))).andExpect(status().isConflict());
        mvc.perform(body(bearer(put(BASE+"/roles/ADMIN/permissions"),admin.access),Map.of("permissions",List.of()))).andExpect(status().isConflict());
    }
    @Test void changeAndResetInvalidateTokens() throws Exception {
        var user=login(member);
        String next=UUID.randomUUID().toString();
        String endpoint=AUTH+"/change-password";
        mvc.perform(body(bearer(post(endpoint),user.access),Map.of("currentPassword",next,"newPassword",next))).andExpect(status().isUnauthorized());
        mvc.perform(body(bearer(post(endpoint),user.access),Map.of("currentPassword",PASS,"newPassword",next))).andExpect(status().isNoContent());
        noAccess(user);
        mvc.perform(cookiePost("/refresh",user.refresh)).andExpect(status().isUnauthorized());
        attempt(member,PASS).andExpect(status().isUnauthorized());
        var changed=issued(attempt(member,next));
        var admin=login(ADMIN);
        mvc.perform(body(bearer(post(BASE+"/users/"+id(member)+"/password-reset"),admin.access),Map.of("newPassword",PASS)))
                .andExpect(status().isNoContent());
        noAccess(changed); login(member);
        assertTrue(count("PASSWORD_RESET")>0);
    }
    @Test void refreshRotationAndReplayRevokeOnlyOneFamily() throws Exception {
        var first=login(member); var other=login(member);
        var next=issued(mvc.perform(cookiePost("/refresh",first.refresh)));
        assertNotEquals(first.refresh.getValue(),next.refresh.getValue());
        mvc.perform(cookiePost("/refresh",first.refresh)).andExpect(status().isUnauthorized());
        noAccess(next);
        mvc.perform(cookiePost("/refresh",next.refresh)).andExpect(status().isUnauthorized());
        mvc.perform(bearer(get(AUTH+"/me"),other.access)).andExpect(status().isOk());
        assertTrue(count("REFRESH_REUSE")>0);
    }
    @Test void simultaneousRefreshCommitsOnlyOneRotation() throws Exception {
        var first=login(member);
        var gate=new CyclicBarrier(2);
        try(var executor=Executors.newFixedThreadPool(2)) {
            Callable<Integer> rotate=()->{
                gate.await(10,TimeUnit.SECONDS);
                return mvc.perform(cookiePost("/refresh",first.refresh)).andReturn().getResponse().getStatus();
            };
            var a=executor.submit(rotate); var b=executor.submit(rotate);
            assertEquals(Set.of(200,401),Set.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS)));
        }
        noAccess(first);
        assertEquals(2,db.queryForObject("SELECT count(*) FROM refresh_tokens WHERE user_id=?",Integer.class,id(member)));
    }
    @Test void logoutAndLogoutAll() throws Exception {
        var first=login(member); var second=login(member);
        mvc.perform(cookiePost("/logout",first.refresh)).andExpect(status().isNoContent());
        noAccess(first);
        mvc.perform(cookiePost("/refresh",first.refresh)).andExpect(status().isUnauthorized());
        var third=login(member);
        mvc.perform(bearer(post(AUTH+"/logout-all"),second.access)).andExpect(status().isNoContent());
        noAccess(second); noAccess(third);
        mvc.perform(cookiePost("/refresh",third.refresh)).andExpect(status().isUnauthorized());
    }
    @Test void expiredRefreshFails() throws Exception {
        var first=login(member);
        db.update("UPDATE refresh_tokens SET expires_at=now()-interval '1 minute' WHERE user_id=?",id(member));
        mvc.perform(cookiePost("/refresh",first.refresh)).andExpect(status().isUnauthorized());
    }
    @Test void tokenValidationRejectsInvalidClaimsAndSignature() throws Exception {
        var session=login(member);
        SignedJWT good=SignedJWT.parse(session.access);
        for(String variant:List.of("issuer","audience","expired","type","signature","tamper")) {
            var claims=new JWTClaimsSet.Builder(good.getJWTClaimsSet());
            switch(variant) {
                case "issuer" -> claims.issuer("other"); case "audience" -> claims.audience("other");
                case "expired" -> claims.expirationTime(Date.from(Instant.now().minusSeconds(60)));
                case "type" -> claims.claim("token_use","refresh");
                default -> { }
            }
            var token=new SignedJWT(good.getHeader(),claims.build());
            byte[] key=KEY.clone();
            if(variant.equals("signature")) new SecureRandom().nextBytes(key);
            token.sign(new MACSigner(key));
            String value=token.serialize();
            if(variant.equals("tamper")) {
                int i=value.lastIndexOf('.')+1;
                value=value.substring(0,i)+(value.charAt(i)=='A'?"B":"A")+value.substring(i+1);
            }
            mvc.perform(bearer(get(AUTH+"/me"),value)).andExpect(status().isUnauthorized());
        }
    }
    @Test void cookiesCorsAndCsrf() throws Exception {
        var session=login(member);
        assertTrue(session.refresh.isHttpOnly()); assertTrue(session.refresh.getSecure());
        assertEquals("Lax",session.refresh.getAttribute("SameSite"));
        for(String path:List.of("/refresh","/logout","/login"))
            mvc.perform(post(AUTH+path).cookie(session.refresh)).andExpect(status().isForbidden());
        mvc.perform(options(AUTH+"/refresh").header("Origin","https://cafe.example")
                        .header("Access-Control-Request-Method","POST")).andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Credentials","true"));
        mvc.perform(cookiePost("/refresh",session.refresh).header("Origin","https://other.example")).andExpect(status().isForbidden());
    }
    @Test void sharedAccountRateLimitSurvivesPeerHeaderChanges() throws Exception {
        for(int i=0;i<10;i++) attempt(member,UUID.randomUUID().toString()).andExpect(status().isUnauthorized());
        mvc.perform(body(cookiePost("/login").header("X-Forwarded-For","192.0.2.1"),
                Map.of("username",member,"password",PASS))).andExpect(status().isTooManyRequests());
    }

    @Test void bearerRequestsPreservePostLoginCsrfCookie() throws Exception {
        var session=login(member);
        var pair=mvc.perform(get(AUTH+"/csrf")).andExpect(status().isOk()).andReturn().getResponse();
        csrfCookie=pair.getCookie("__Host-poker-csrf");
        csrfHeader=json.readTree(pair.getContentAsByteArray()).get("token").asText();
        var read=mvc.perform(bearer(get(AUTH+"/me").cookie(csrfCookie),session.access))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertNull(read.getCookie("__Host-poker-csrf"));
        issued(mvc.perform(cookiePost("/refresh",session.refresh)));
    }

    @Test void rejectsExtraIdentityFieldsAndOverlongPassphrases() throws Exception {
        mvc.perform(body(cookiePost("/login"),Map.of("username",member,"password",PASS,"role","ADMIN")))
                .andExpect(status().isBadRequest());
        var session=login(member);
        mvc.perform(body(bearer(post(AUTH+"/change-password"),session.access),
                Map.of("currentPassword",PASS,"newPassword","á".repeat(40))))
                .andExpect(status().isUnprocessableEntity());
        attempt(member,"x".repeat(73)).andExpect(status().isUnauthorized());
        var rid=UUID.randomUUID().toString();
        mvc.perform(bearer(post(AUTH+"/logout-all").header("X-Request-ID",rid),session.access))
                .andExpect(status().isNoContent());
        assertEquals(2,db.queryForObject("""
                SELECT count(*) FROM audit_logs WHERE request_id=? AND actor_id=? AND target=?
                AND action IN ('LOGOUT_ALL','REFRESH_REVOKED') AND details='{"result":"SUCCESS"}'::jsonb
                """,Integer.class,UUID.fromString(rid),id(member),id(member).toString()));
    }
}
