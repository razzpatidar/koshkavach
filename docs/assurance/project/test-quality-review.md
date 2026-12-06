# Test quality review

Status: Draft — agent review; human review pending.

OptimizationTest asserts exact nanos, immutable collection rejection, cache identities and full-batch consistency under concurrent merges. Seeded sparse-service and chunking tests compare against independently accumulated totals/reference parses. CSV recovery checks exact accepted/skipped counts and total dollars, not merely non-null output. Interruption uses queued tasks and a completion latch to prove no late ledger writes. CheckServiceTest asserts report identity reuse, budget invalidation, old/new captured totals, DLQ attempt counts and successful-alert deduplication. Node tests assert render-call sets, request paths/counts and discarded stale/logout results. ApiTest checks status/header/shape compatibility and exact cache-version policies.

No mutation tool is configured; mutation survival/score is not claimed. Node tests exercise script behavior in a minimal DOM fixture, not visual rendering or browser integration. JaCoCo reports are raw branch measurements without an invented policy threshold. Independent agent review is not human security/coverage approval.

AccessPolicyTest asserts production rejection, server role precedence, explicit demo opt-in, loopback enforcement, weak/ambiguous key rejection and retired-key rejection. ApiTest exercises authenticated role enforcement and matrix-parameter routing; ClosedApiTest starts with no credentials and proves fail-closed HTTP behavior. Dashboard sign-in tests assert the server-selected role and absence of token persistence.

AWS tests assert exact nanos, distinct concurrent attempt results, one conditional successful record, complete multi-page reads, tied recent-order boundaries, long-key behavior, real SQS message identities, error propagation, retained ledger after missing S3 source, and restart rehydration. Configuration/IaC guards are independently exercised. Packaged subprocess execution is behavioral evidence; its branches are not instrumented by the parent test agent.
