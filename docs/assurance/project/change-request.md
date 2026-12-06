# Optimization and assurance setup

Status: Draft — implementation and human review pending.

Scope: ledger/import/evaluation ID-AL2 (operational cost state); dashboard/static assets ID-AL3; server authentication and credential-handling UI ID-AL1. No payments or production deployment. Requirements below are derived from the requested optimization; human ownership and approval remain pending.

Authoritative state remains the synchronized in-memory ledger and server budget repository. Cached snapshots must be immutable, invalidated on writes/clear, and preserve untouched month identities. Evaluation reuse must invalidate on budget changes and must not suppress DLQ replay. CSV parsing must preserve accepted/skipped counts and malformed-line recovery. Progress must not rebuild unchanged report sections. Refresh requests must be single-flight and discard stale session/month responses. Versioned assets may be cached; HTML and API responses must revalidate.

Plan: add snapshot/month caches, sparse service counters, incremental evaluation and independent replay, chunk-local CSV aggregation, section versions and guarded refresh, bounded recent-alert retrieval and constant-time DLQ emptiness. Keep existing REST fields and add optional report version. Configure actual build/unit/integration/frontend/format checks; do not claim missing static/coverage/dependency tools passed.

Failure cases: snapshot mutation, clear during reads, concurrent merges/checks, stale budgets, parse fallback double counting, invalid chunk size, parse failure/interruption, out-of-order browser responses, stale ETags, wrong static asset version. Add deterministic regression/property tests and compare isolated baseline/optimized workloads with fixed inputs and warmup. No customer data.

Rollback: restore changed source/build/config files from Git and rebuild; no persisted schema or data migration. In-memory data is lost on restart as before. Baseline source is retained locally in artifacts/baseline (not release evidence).

Release remains blocked without committed final inputs, human review, assigned owner, and human security acceptance of the configured-token authentication boundary. No approvals or waivers will be fabricated.

Security scope expanded after the harness review identified default ADMIN access. SEC-AUTH-001 is implemented through server-owned bearer capabilities, trusted SecurityContext audit identity, explicit loopback demo opt-in, name-bound protected resources, and negative/default-no-credentials integration tests. This is reversible code/configuration work; operator secret provisioning, TLS, credential lifecycle and human security approval remain external obligations.

AWS follow-up: see localstack-change-request.md and aws-review.md for new adapters, durable records, S3 replay, failure cases and deployment boundaries.
