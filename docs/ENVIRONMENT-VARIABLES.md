# Environment variables

Use Backend/.env.production.example as a template, never as a credential file. Frontend VITE_* values are public build inputs; never place secrets there.

| Variable | Purpose |
|---|---|
| SPRING_PROFILES_ACTIVE | prod |
| PORT | Cloud Run injects the listening port, default 8080 locally |
| DB_URL / DB_USER / DB_PASSWORD | Runtime JDBC URL, login and secret-backed password |
| MIGRATION_DB_URL / MIGRATION_DB_USER / MIGRATION_DB_PASSWORD | Separate direct connection and schema owner for controlled migrate/validate |
| FLYWAY_ENABLED | true only in migration-enabled verification/provisioning; false in serving Cloud Run template |
| DB_POOL_SIZE / DB_POOL_MIN_IDLE | 5 / 0 initially |
| DB_POOL_MAX_LIFETIME / DB_POOL_IDLE_TIMEOUT | 1800000 / 60000 ms; tune against provider session limits |
| JWT_SECRET | Cryptographically random HS256 key from Secret Manager; >=32 random bytes |
| JWT_ISSUER / JWT_AUDIENCE | Stable production issuer/audience; changing them invalidates tokens |
| COOKIE_SECURE / COOKIE_SAMESITE | true / Lax with same-origin Pages proxy |
| CORS_ORIGINS | Exact https://PROJECT.pages.dev; no wildcard |
| PROXY_AUTH_ENABLED / PROXY_SHARED_SECRET | true and independent >=32-character random proxy key |
| BOOTSTRAP_ENABLED | false on serving revisions |
| BOOTSTRAP_USERNAME / PASSWORD / EMAIL | Temporary controlled first-admin provisioning only |
| JAVA_TOOL_OPTIONS | Default heap max 60%, initial 15%, exit on OOM, UTF-8; adjust with measured memory |
| Cloudflare API_ORIGIN | Fixed https://SERVICE-HASH.asia-southeast1.run.app origin, no path |
| Cloudflare PROXY_SHARED_SECRET | Same secret as backend; encrypted Function environment binding |

JDBC example: `jdbc:postgresql://PROVIDER_HOST:5432/DATABASE?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory`. This uses the Java trust store and verifies hostname; if provider CA is not trusted, install its official CA or use an explicit sslrootcert file. Never use NonValidatingFactory or sslmode=require as a substitute for verification. See [pgJDBC TLS](https://jdbc.postgresql.org/documentation/ssl/). Provider direct/session-pooler hostnames and IPv4 availability must be checked on the approved account.

QA-only variables (QA_PASSWORD, QA_OUTPUT_DIR, QA_TLS_KEY/CERT, QA_SINGLE_INSTANCE, COMPOSE_PROJECT_NAME) belong to local scripts and must never be configured in production.
