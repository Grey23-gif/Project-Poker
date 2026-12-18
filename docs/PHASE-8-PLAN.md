# Phase 8 — checkpoint 28/11/2026

Scope: 8A production preparation, then 8B local capacity evidence if 8A has no blocker. Stop before 8C; no cloud accounts, resources, billing, deployment, commit or push are authorized.

## Current source

UAT baseline: 127 endpoints/UI operations, 27 business tables, V1–V12. Preserve applied SQL; next migration V13. Legacy remains read-only. Root Git resolves to D:/, not this project; Frontend also has a nested repository. Existing changes are preserved. Move/reconcile repository boundaries manually before activating GitHub Actions; never initialize/reset automatically.

## 8A work

- Coordinated Spring Boot 4.1.3 / Framework 7.0.11 upgrade, Java 21 unchanged; Jackson 3, Springdoc 3.2.1 and Testcontainers 2 adapted.
- Fresh Maven verify 55 passed, zero failures/skips (52 regression + 3 proxy checks).
- Cloudflare fixed-origin signed proxy and local tests (2 passed). Production config, Cloud Run template, CI verification and dispatch-only deployment gates prepared.
- Current packaged runtime OSV: zero advisories across 160 coordinates/103 JARs. npm audit: zero. Container scan and full Chrome regression still running at this checkpoint.
- Production QA stack pj8qa4b80a9f8 has PostgreSQL and two constrained instances, separate secrets/volume; HTTPS gateway localhost:15200 uses the actual Pages handler and production dist.

Evidence is ignored under Backend/.local/phase8. No demo data is copied into production image. Existing pjpoker-demo and pjpoker-local databases are preserved.

## Next actions

1. Complete container scan and 26 Chrome tests; finish two-instance HTTPS smoke and correct any failures.
2. Finish TLS/role/migration/backup procedures and evidence; measure local startup/runtime.
3. Only after 8A blockers clear, generate QA capacity cohorts and load/poll benchmarks. Do not substitute estimates for measurements.
4. Finalize deployment/cost/provider documentation using current official pricing; flag hosted TLS, latency, scale-to-zero and billing as unverified until approved 8C.
