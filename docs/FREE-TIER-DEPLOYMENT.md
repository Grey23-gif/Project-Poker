# Free-tier deployment decision

No resources or subscriptions were created. The architecture is prepared for Pages Free + Cloud Run Singapore + PostgreSQL Free. A zero-VND target is not a zero-cost guarantee: polling, Singapore outbound transfer, cold starts, retained images, logs and database activity consume quotas.

At the official prices checked on 28/11/2026, [Neon Free](https://neon.com/pricing) includes 1 GB storage and 100 CU-hours/project/month. At 0.25 CU, 8/12/16 hours/day for 30 days requires 60/90/120 CU-hours before idle wake periods and background queries. The 16-hour case exceeds the free allowance; the 12-hour case leaves little reserve. Storage does not solve compute exhaustion. No automatic plan upgrade is authorized.

[Supabase Free](https://supabase.com/pricing) provides 500 MB database on shared compute; projects can pause after low activity and managed daily backups are not a Free-plan guarantee. Local capacity does not include provider-owned schemas/extensions or production bloat. Use DATABASE-CAPACITY-PLANNING.md for measured application data, and retain safety margin. Choose Supabase Free initially if 16-hour daily service and the measured dataset fit its storage with reserve; choose Neon Free for shorter hours only after verifying idle suspension and CU/egress budget. Neither option has been benchmarked remotely. Do not split historical records among free projects to evade capacity limits.

The practical first configuration is Cloud Run 1 CPU/1 GiB/min0/max1/concurrency20/pool5, same-origin proxy, and a PostgreSQL Free project in Singapore if available. Confirm PostgreSQL 17 and region availability in the account. If free limits cannot satisfy measured operation, stop and present the constraint; do not enable billing upgrades, delete business history or create extra services to hide the cost.

See CLOUD-COST-ESTIMATION.md for request/compute/egress modeling and CLOUD-CAPACITY-REPORT.md for the measured limitations. Render, paid Cloud SQL, domain purchase and VPS are excluded.
