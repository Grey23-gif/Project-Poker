# Production architecture

The prepared target is Cloudflare Pages Free (static React dist and a Pages Function), Google Cloud Run asia-southeast1 (Spring), and managed PostgreSQL (Neon Free or Supabase Free). Artifact Registry, GitHub Actions with Workload Identity Federation, Secret Manager, Cloud Monitoring and Cloud Logging complete the design. Only free provider subdomains are required. No cloud resource has been created or deployed.

```mermaid
flowchart LR
  Browser -->|HTTPS same origin| Pages[Cloudflare Pages]
  Pages -->|Fixed origin HTTPS + HMAC| Run[Cloud Run Spring API]
  Run -->|JDBC TLS verify-full| DB[Managed PostgreSQL]
  Secrets[Secret Manager] --> Run
  Actions[Manually approved GitHub Actions] --> Registry[Artifact Registry image digest]
  Registry --> Run
```

Initial Cloud Run template: 1 vCPU, 1 GiB, min 0, max 1, concurrency 20, request-based billing, startup CPU boost, 60-second request timeout. Hikari max 5/min idle 0. Reserve additional database connections for migration, provider tooling and administration. Two-instance QA is a correctness test; it does not authorize production scaling to two instances.

Pages Function routes only /api/*; actual forwarded paths must start /api/v1/. API_ORIGIN is a fixed HTTPS *.run.app origin with no credentials, path, query or fragment. The browser cannot choose an upstream. API responses are never cached or retried. Authorization, CSRF, cookies, status and CSV disposition are forwarded. Static assets use immutable hash caching; HTML revalidates. Pages serves SPA fallback for deep links when no top-level 404.html exists.

The Cloud Run origin remains reachable for platform probes, but every business request requires a valid timestamped proxy HMAC. Application JWT, RBAC, ownership and CSRF remain independently enforced. The direct health endpoint returns no database details. No public load balancer, VPC connector, domain purchase, Cloud SQL or Render service is proposed.

Runtime database identity owns no schema. A separate migration owner validates/applies SQL before a release; serving revisions use FLYWAY_ENABLED=false. The local production simulator intentionally uses a separate QA PostgreSQL container; it is not evidence of hosted TLS, pooling, latency, cold starts or billing.

## VPS supersedes earlier architecture

The current approved preparation target is a single Ubuntu24.04 VPS: Nginx/React -> internal Spring Java21 -> internal PostgreSQL17. deploy/vps/compose.yml publishes only Nginx80/443. Previous Cloud Run/Pages/Neon design above is historical and must not be deployed. No cloud provider dependency is required at runtime. Full-stack constrained benchmark is pending, not covered by previous app-only results.
