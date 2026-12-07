# AWS / LocalStack assurance review

Status: Draft — agent assessment; human review pending.

AWS adapters are ID-AL2 operational state/integration, with security-sensitive credential routing. Existing ACCESS/WEB authentication remains ID-AL1. No real AWS deployment or real-account request is made by verification. All integration clients explicitly target the local emulator using dummy credentials; AWS mode is tested through configuration guards without making live calls.

Independent read-only review identified and corrected:

- Long project identifiers could fit budget rows but overflow the alert-index sort key after SNS delivery. Business keys now use fixed SHA-256 keys; full identifiers remain in payloads. A 2,000-byte Unicode identifier is tested through budget, SNS, dedup/history and DLQ operations.
- A successful budget write followed by an audit failure could prevent evaluation indefinitely. Scheduled checks now compare authoritative budgets before skipping; a fault-aware audit regression proves recovery with an unchanged ledger.
- AWS SDK environment/profile endpoint overrides could survive switching away from LocalStack. AWS mode now requires the same AWS_IGNORE_CONFIGURED_ENDPOINT_URLS setting recognized by the SDK; host launchers, container and ECS example set it. LocalStack still uses an explicit per-client endpoint and dummy credentials.
- Long resource prefixes could exceed S3's bucket-name length in longer regions. CloudFormation bounds prefixes to 24 characters; tests check all SDK region identifiers.

Verified transaction design: alert marker and time index are written atomically with a conditional marker Put. IAM PutItem permission governs transaction Put operations; no unsupported TransactWriteItems action is invented. Duplicate success records return false, while other transaction failures propagate. DLQ increments use one atomic UpdateItem. Query pagination is exercised with a two-item page size. Recent alert selection reads full boundary timestamp groups and uses bounded memory so equal-time ID ordering matches the port contract.

External atomicity: SNS publish and DynamoDB recording are separate; duplicates are possible after ambiguous publish responses/crashes. One application instance is supported. No distributed notification exactly-once guarantee or durable multi-file ledger is claimed. Audit sequence allocation and entry write can leave gaps after interruption; errors propagate. Cloud reset/delete spans partitions and may be partial on outage; operators must reconcile before retrying. No automatic TTL/retention deletion policy is introduced.

Failure evidence includes actual missing-topic SNS -> durable DLQ -> successful SQS delivery, missing S3 object without ledger erasure, canonical S3 replay after packaged-process restart, and an isolated HTTP 503 DynamoDB response that must fail rather than return an empty/memory repository. These are controlled local tests, not disruptions to shared service resources.

Deployment: resource creation uses separate reviewed CloudFormation; application IAM grants table item operations, configured-bucket reads and configured-topic publish only. Data bucket/table use retain policies. Fargate example requires operator-provided task execution role, image digest, secrets, networking and TLS; it is not automatically deployed. Secrets and LocalStack license tokens are absent from repository inputs. Container base digests and observed image build result are recorded with the final verification evidence; dependency advisory scanning and real AWS IAM/quota verification remain unperformed.

Human release/security/coverage/transaction approvals, assigned ownership, committed inputs, protected CI, dependency scan/locks and recovery policy remain release prerequisites. Agent inspection is not a human approval.

DERIVED-AWS-001 bounds project identities to 4,096 valid UTF-8 bytes in the shared domain; import violations count as skipped, and budget construction rejects them. This intentionally replaces the prior unbounded identifier contract in both memory/cloud modes. A transport-size guard independently rejects oversized encoded SNS payloads before a client call. Boundary tests cover ASCII, Greek, surrogate pairs and malformed surrogate sequences.

A final payload review added DERIVED-AWS-001: well-formed project identities are limited to 4,096 UTF-8 bytes across domain construction/imports, and oversized freeform encoded alerts are rejected before calling SNS. This bounds normal engine alerts well below the default topic/item limits while still supporting the long-Unicode storage-key regression.
