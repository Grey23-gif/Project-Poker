# Production security

The existing JWT/access-session checks, refresh rotation, BCrypt cost 12, CSRF, permission checks, transaction locks, idempotency and audit infrastructure are retained. The upgraded runtime and proxy were tested without modifying UI or applied migrations.

## Trusted ingress

Pages reads the platform-owned CF-Connecting-IP and signs UTF-8 `timestamp\nMETHOD\n/path?query\nclientIP` with HMAC-SHA256. The outbound secret never reaches browser code. Spoofed Forwarded/X-Forwarded/CF/X-PJ headers are removed. Spring verifies the signature in constant time, bounds clock skew to 30 seconds and accepts numeric IPs only; verified peer replaces getRemoteAddr for the existing PostgreSQL LoginThrottle. server.forward-headers-strategy stays none. An untrusted client cannot gain trust by sending a forwarded-IP header. Health GET /actuator/health is the sole unsigned platform-probe exception.

Production must set PROXY_AUTH_ENABLED=true and the same independently generated >=32-character key in Secret Manager and Cloudflare Function secrets. Current shared-key protocol authenticates trusted ingress, not a user; JWT/CSRF remain required. TLS protects signed request metadata in transit. Rotate by coordinating both services during a maintenance window; a dual-key overlap protocol is not implemented. Never log proxy signatures, JWTs, cookies, passwords or connection credentials.

## Configuration

- prod profile, Secure HttpOnly refresh cookie with __Host prefix, SameSite Lax and exact Pages HTTPS CORS origin.
- Public OpenAPI/Swagger and sensitive Actuator endpoints disabled; stack trace and exception messages are not returned.
- Structured logs with request correlation; business audit remains PostgreSQL. Set retention and budget alerts before enabling traffic.
- Runtime container is non-root, Java 21, memory-capped, graceful 25-second shutdown. No .local files, demo seed scripts or env files enter the image.
- Use least-privilege runtime database credentials, verified TLS, direct migration credentials and validate-on-migrate. Do not use transaction pooling for migration.
- Bootstrapping is disabled in the serving template. Provision the first admin once using temporary secret-backed bootstrap credentials in an approved controlled run; disable and retire the temporary secret afterward.

OSV and npm currently report zero. Container scan has no HIGH/CRITICAL; MEDIUM/LOW findings remain and are not declared non-exploitable. Re-scan the exact release digest, review newly published advisories, configure secret rotation and test actual provider controls in Phase 8C. No security exception has been approved.

Cloud Run template overrides the local 25-second graceful phase to 8 seconds because the platform allows 10 seconds from SIGTERM to SIGKILL. See https://docs.cloud.google.com/run/docs/container-contract . Long mutations retain transactional/idempotent recovery; actual platform shutdown behavior remains an 8C verification gate.

## VPS trust boundary replaces Pages HMAC

For the VPS topology only, PROXY_AUTH_ENABLED=false and Tomcat native RemoteIpValve trusts the exact Nginx container IP10.88.30.10. Nginx overwrites X-Forwarded-For with its TCP peer, forces https, strips Forwarded/CF/X-PJ headers. Backend has no published port; PostgreSQL is on an internal network. Do not expose Backend or broaden trusted proxies. This configuration must pass spoofed-header/login-limit QA before production approval. DB connection is within the isolated Docker network on the same host; hosted TLS instructions above belong to the superseded cloud design. Runtime least privilege and secret-file review remain required before release.
