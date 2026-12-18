# Spring upgrade — 28/11/2026

Phase 8A upgraded the coordinated parent from Boot 3.5.16 / Framework 6.2.19 to Boot 4.1.3 / Framework 7.0.11. Java 21 and PostgreSQL 17 remain unchanged. No applied migration, API endpoint, authentication flow or business rule was replaced.

## Why an upgrade was needed

The previous OSV findings correspond to [CVE-2026-47890](https://spring.io/security/cve-2026-47890/) (SSE view fragments with attacker-controlled content) and [CVE-2026-47884](https://spring.io/security/cve-2026-47884/) (XsltView with implicit view resolution). Vendor severity differs from the scanner classification. Existing JSON controllers do not implement these view paths, which reduces exposure but does not constitute an accepted security exception. OSS Framework 7.0.9 fixes both; old 6.2 fixes require the appropriate commercial maintenance release. The selected maintained BOM contains a later fixed release.

Compatibility references: [Boot requirements](https://docs.spring.io/spring-boot/4.1/system-requirements.html), [Boot 4 migration guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide), [Springdoc compatibility](https://springdoc.org/).

## Changes and evidence

- Boot starters use webmvc, flyway and webmvc-test modules. Remove earlier individual dependency overrides and use the parent BOM.
- Jackson 3 uses tools.jackson; immutable ObjectMapper configuration uses rebuild(). Jackson 2 defaults and strict unknown-property rejection are preserved explicitly.
- Springdoc 3.2.1; Testcontainers PostgreSQL 2 package/artifact; MockMvc import moved to the Boot MVC test module.
- Flyway runtime 12.4.0 validates the existing V1–V12 checksums; no migration was edited.
- Fresh Maven clean verify: 55 passed, 0 failed, 0 skipped, including all 52 UAT regression tests and three new proxy tests. All 26 Chrome regression tests passed against the upgraded backend.
- OSV: 160 coordinates, 103 packaged JARs, zero findings. npm audit: zero vulnerabilities. Trivy 0.76.2: zero HIGH/CRITICAL; remaining base-image findings are recorded in PHASE-8A-TEST-REPORT.md.

This is a major framework upgrade despite the preserved application architecture. Re-run the release gates for the final image digest and test managed PostgreSQL/TLS in approved Phase 8C. Do not downgrade only Framework while keeping the Boot 4 BOM.
