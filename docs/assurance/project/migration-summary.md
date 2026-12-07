# Migration and compatibility

Status: Draft — human review pending.

No persistent data format, database or migration changes. Kotlin ProjectMonthSnapshot.daily now exposes NavigableMap rather than mutable TreeMap; its values and service/project collections are immutable. Consumers mutating snapshot internals must use their own copy. LedgerSnapshot.dailyTotals still returns a defensive mutable TreeMap.

REST changes are additive: reportVersion/stateVersion/mutationVersion and GET /api/ingest/status. Old /api/state clients still receive the complete payload. New frontend detects missing reportVersion and renders all reports for old servers. HTML and unversioned/wrong-version assets retain no-store/no-cache. Only current versioned JS/CSS are immutable-cacheable. Old version URLs are never marked immutable by the new server.

Package output remains the Quarkus fast-jar directory used by existing launchers; assuranceBundle adds a ZIP containing the entire runtime, not only the thin launcher JAR. Roll back frontend/backend together; no schema conversion is needed.

Authentication is an intentional security compatibility change: protected /api routes now require configured bearer credentials; /api/health and static assets remain public. X-Kavach-Role and mock bearer strings are accepted only in explicitly enabled loopback demo mode. GET /api/session supplies the verified role. Callers must migrate to Authorization: Bearer credentials or explicitly opt into the local demo. Browser reload requires reauthentication; credentials are never persisted.

AWS mode provisions a new opt-in DynamoDB pk/sk schema with fixed SHA-256 business keys and complete project identities in payloads. There is no existing released DynamoDB schema to migrate. A shared CloudFormation template defines the emulator/AWS resources; the application never creates them. Ledger recovery is canonical S3 replay, not automatic persistence of HTTP/file uploads. Selecting memory mode leaves cloud data intact.

DERIVED-AWS-001 bounds project identities to 4,096 valid UTF-8 bytes in the shared domain; import violations count as skipped, and budget construction rejects them. This intentionally replaces the prior unbounded identifier contract in both memory/cloud modes. A transport-size guard independently rejects oversized encoded SNS payloads before a client call. Boundary tests cover ASCII, Greek, surrogate pairs and malformed surrogate sequences.
