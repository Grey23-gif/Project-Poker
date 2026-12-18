# CI/CD preparation

.github/workflows/verify.yml prepares Java 21 and Node 22, runs Maven/PostgreSQL Testcontainers, frontend typecheck (including the Function), zero-warning Oxlint, seven unit/two proxy tests, build, npm audit, OSV HIGH/CRITICAL/unknown gate, Docker build and Trivy HIGH/CRITICAL gate. Scanner transport errors also fail the job. Local Chrome regression runs with verify-phase7.ps1 on isolated Compose projects; the Windows runner is not claimed to have run on GitHub-hosted Linux.

deploy-approved.yml is workflow_dispatch only, default VALIDATE_ONLY. Deployment requires DEPLOY_APPROVED, repository variable PRODUCTION_APPROVED=true, and the production environment gate. Do not set any of these during 8A/8B. Configure required reviewers where the GitHub plan supports them; otherwise add an equivalent reviewed release control before activation. Use GitHub OIDC Workload Identity Federation, narrowly bound to the repository/environment, not a long-lived service-account JSON key.

Phase 8C must supply project ID, WIF provider, deploy/runtime service accounts, an already scanned Singapore Artifact Registry image digest, Cloudflare account/project, a pinned tested Wrangler version and restricted Cloudflare API token. The prepared workflow deliberately fails without reviewed deploy/cloudrun.approved.yaml and deploy/production-checks.approved.txt. These are release inputs, not fabricated cloud identifiers. The checklist must contain migration validation, backup/restore evidence and the approved digest. A mere file is not a substitute for human release review.

Important local repository finding: the current root resolves to D:/ and Frontend has a separate nested Git repository. Workflow files under D:/PJ-Poker/.github are therefore not automatically root workflows. Reconcile the intended repository boundary and frontend source ownership before enabling CI. No Git metadata has been reset, initialized, committed or pushed by this task.

Before activation, pin action revisions to reviewed immutable SHAs, configure least-privilege token scopes and retention, and run the workflows on an approved branch. These hosted runs and WIF/IAM controls remain unverified. A failed scan, build, test or unapproved migration blocks release. Roll back by redeploying a previously approved compatible image digest; never reset PostgreSQL or undo applied SQL automatically.

## Current VPS workflow checkpoint

Cloud deployment workflow has been replaced with a manual GHCR image publish preparation. It runs Maven and frontend quality/build plus scans before push; no workflow has been dispatched and no image published. User approval/environment gates are required. SSH deployment workflow, pinned actions, secret scan and full hosted verification remain pending. Previous WIF/Cloudflare instructions above are historical. Repository root/nested Frontend issue still needs resolution before GitHub can execute these workflows from the intended project.
