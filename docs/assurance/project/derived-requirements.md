# Derived requirements

Status: Draft — human review pending.

Caching introduces snapshot-mutation and stale-version failure modes. REQ-LEDGER-001 requires immutable map/list wrappers before caching. REQ-EVAL-001 requires atomic publication and one captured evaluation state per response. REQ-UI-001 requires notification/state revisions as well as report revisions so DLQ updates are visible during imports. REQ-UI-002 rejects responses after logout or month changes. REQ-INGEST-001 requires tentative CSV aggregation to be discarded before line recovery and cancelled parsing to never merge after return.

SEC-AUTH-001 closes the discovered mock-admin bypass with locally configured Admin/Viewer capability tokens and explicit loopback-only demo mode. No Cognito/JWT or cloud provider integration is claimed. These criteria derive from implementation review; no human approval is implied.

AWS review derives consistent fixed-length storage keys before external side effects, authoritative budget comparison after partial audit failure, SDK endpoint isolation when moving to AWS, and S3 resource-name bounds (REQ-AWS-001/002, OPS-AWS-001).

DERIVED-AWS-001 bounds project identities to 4,096 valid UTF-8 bytes in the shared domain; import violations count as skipped, and budget construction rejects them. This intentionally replaces the prior unbounded identifier contract in both memory/cloud modes. A transport-size guard independently rejects oversized encoded SNS payloads before a client call. Boundary tests cover ASCII, Greek, surrogate pairs and malformed surrogate sequences.
