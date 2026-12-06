# AWS adapters and LocalStack

Status: Draft — human review pending.

Scope: new AWS backend ID-AL2 (durable operational records and external delivery); existing authenticated API ID-AL2; deployment/configuration ID-AL2. Authentication is retained unchanged. No AWS deployment or real-account calls are authorized or performed.

REQ-AWS-001: explicit memory/localstack/aws modes, isolated emulator credentials/endpoint, normal AWS SDK credential chain on AWS, bounded calls, no silent fallback. REQ-AWS-002: DynamoDB budget/alert/DLQ/audit stores preserve nanos, conditional deduplication, atomic attempt counters and pagination. REQ-AWS-003: authenticated S3 ingestion streams from a configured bucket, refuses invalid keys and preserves existing ledger on object-open failure. REQ-AWS-004: SNS publishes the alert contract and delivery failures remain replayable. OPS-AWS-001: pinned Compose/SDK/container inputs, idempotent infrastructure, executable integration/smoke commands and AWS configuration guidance.

Architecture: application domain ports remain unchanged; adapters own SDK mapping. One DynamoDB table uses partition/sort keys, atomic conditional alert/index transactions, atomic DLQ counters and a durable audit sequence. S3 is the configured usage source. SNS -> SQS subscription supplies observable local notifications. The reporting ledger remains process-local: one application instance, replay a configured S3 source on restart, no autoscaling/exactly-once delivery claim. SNS and DynamoDB are not one transaction; send/record crash windows may deliver duplicates. No destructive retention/TTL policy is inferred.

Tests: isolated uniquely named emulator resources; real S3/DynamoDB/SNS/SQS SDK operations, restarted adapter reads, concurrent deduplication and counters, pagination, S3 malformed/missing inputs and outage behavior; memory and authenticated API regressions; configuration tests without AWS calls. Existing licensed LocalStack is available locally; tests will not restart it or touch unrelated resources. Tests delete only their own uniquely named fixtures.

Rollback: select memory mode for the previous local behavior; retain AWS resources/data. Local bootstrap and CloudFormation are separate from application startup. Default AWS application IAM cannot create infrastructure. Cloud resource deployment and deletion remain operator actions.
