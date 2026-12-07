# Requirements review

Status: Draft — human acceptance and ownership pending.

assurance/requirements.json is the machine-readable source for this change. REQ-LEDGER-001/002 cover immutable cache invalidation, exact sparse service remapping and batch concurrency. REQ-INGEST-001 covers CSV counts, recovery, interruption and invalid bounds. REQ-EVAL-001 covers reuse, budget/reset invalidation and atomic result/revision publication. REQ-ALERT-001 covers bounded recent ordering, retries and deduplication. REQ-UI-001/002 cover progress payloads and stale/single-flight requests. REQ-ASSET-001 covers exact-version caching. REQ-PERF-001 covers repeatable measurements. OPS-BUILD-001 covers real commands and evidence preservation.

These are derived acceptance criteria for the requested optimization, not owner-approved policy. SEC-AUTH-001 now covers server-owned bearer credentials, trusted audit identity, default rejection of missing/forged credentials, and explicit loopback-only demo opt-in. Negative unit/HTTP tests verify these behaviors; human security approval remains pending.

LocalStack follow-up adds REQ-AWS-001/002/003/004 and OPS-AWS-001: explicit backend/credential isolation; DynamoDB precision/pagination/conditional state; authenticated S3 source/replay; SNS failure/recovery; shared infrastructure and packaged-app integration. See docs/LOCALSTACK.md and aws-review.md for limitations.
