# Release notes

Status: Draft — not approved for production.

Reuse immutable ledger/month snapshots; store only service totals present in a project; reuse unchanged monthly evaluation reports; retry failed deliveries independently; aggregate CSV rows locally before commit/recovery; expose lightweight ingest progress; avoid unchanged chart/card/list renders; serialize refreshes and discard stale responses; cache only exact-version static assets; select recent alerts with bounded memory and inspect DLQ emptiness without sorting.

Add project assurance module classifications, requirements/traces, real checks, JaCoCo reports, compiler warning enforcement, regression tests and a complete runtime ZIP. Replace default mock-admin access with configured server bearer tokens and trusted audit actors; keep local demos behind --demo-auth / -DemoAuth and a loopback bind. No production deployment, durable storage, Cognito integration or human approval is included.

Add LocalStack/AWS backend profiles using the same S3/DynamoDB/SNS SDK adapters, observable SNS-to-SQS notifications, authenticated S3 ingestion/startup replay, a shared resource stack, nonroot JDK-25 container and Fargate task-definition example. Default remains offline memory mode. No Lambda/Cognito integration or autoscaling guarantee is introduced.
