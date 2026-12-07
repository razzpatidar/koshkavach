# Threat and failure analysis

Status: Draft — human review pending.

Trust flow: browser/usage file -> REST -> ingestion/check service -> in-memory ledger/budgets -> reports and log sink. Ledger and budgets are authoritative; browser state and cached reports are displays. SEC-AUTH-001 replaces caller-controlled roles with server-configured bearer credentials. Missing/forged credentials are rejected; protected API reads also require authentication. Explicit mock mode requires a loopback bind.

| Failure/interleaving | Required outcome and mitigation |
| --- | --- |
| Writer merges while reader snapshots | One lock protects each complete batch; returned snapshots cannot mutate cached state. |
| Older month unchanged while new month receives data | Reuse immutable month identity; changed month alone rebuilt. |
| Budget mutation after captured budget list | Current evaluation uses its captured list; save/delete triggers another serialized check. |
| Check publishes while state is serialized | Capture one immutable CheckSnapshot containing reports and revision. |
| DLQ retries during long ingestion | stateVersion changes force complete state refresh independently of reportVersion. |
| Malformed CSV after valid tentative rows | Discard tentative accumulator and recover linewise; no double counting. |
| Interrupted coordinator/rejected task | Cancel bounded pending work cooperatively; workers never merge shared state. Partial earlier batches remain visible as before. |
| Month/session changes during HTTP request | Single-flight and generation/month checks discard obsolete results. |
| Wrong asset version URL | Never immutable-cache response under an unmatched version. |
| Duplicate imports | Existing additive semantics; no exactly-once import claim or persistence introduced. |

No distributed locks or multi-instance guarantees are claimed. Existing Long overflow and input cardinality limits need separate owner-approved bounds before treating the prototype as an authoritative financial ledger. No security/performance guarantee is inferred from test pass counts.

AWS boundary: callers provide an S3 key, not an endpoint/bucket/credentials. AWS mode rejects emulator endpoint configuration and requires the SDK ignore-configured-endpoints setting; LocalStack mode never uses real credential providers. LocalStack fixtures are randomly prefixed and isolated. Durable alert marker/index writes are atomic; notification delivery is not a cross-service transaction. Configuration errors, malformed data and dependency failure do not fall back to memory.
