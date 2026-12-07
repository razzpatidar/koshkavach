# Changed requirements

Status: Draft — human review pending.

The imported harness had no project requirements or traces. This change introduces the criteria listed in requirements.md and assurance/requirements.json. Existing budgets, monthly thresholds, one-alert-per-project/month/severity, CSV/JSONL input, and existing /api/state fields retain their meanings.

Additive REST fields: reportVersion (report changes), stateVersion (evaluation/notification changes), mutationVersion (simulation/admin flags). New GET /api/ingest/status supplies ingestion state and these revisions without project reports. Existing state ETag behavior remains. No release approval or ownership has been inferred from the request.

AWS follow-up adds opt-in localstack/aws backend profiles, durable DynamoDB stores, SNS delivery and GET-stream S3 ingestion via POST /api/ingest/s3. Existing offline routes/contracts remain. REQ-EVAL-001 now includes recovery when a budget write succeeds but its subsequent audit write fails. The harness integration step requires LocalStack; an unavailable emulator is a failed check, not a skip.

DERIVED-AWS-001 bounds project identities to 4,096 valid UTF-8 bytes in the shared domain; import violations count as skipped, and budget construction rejects them. This intentionally replaces the prior unbounded identifier contract in both memory/cloud modes. A transport-size guard independently rejects oversized encoded SNS payloads before a client call. Boundary tests cover ASCII, Greek, surrogate pairs and malformed surrogate sequences.
