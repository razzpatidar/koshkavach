# Operations and recovery

Status: Draft — operator review pending.

This application stores ledger, budgets, alerts and DLQ only in memory. Restart or rollback loses that state. Keep original usage exports outside the process and replay them after restart; do not describe this as durable recovery or exactly-once ingestion. Reingesting with reset=false deliberately adds usage again.

Rollback the source/build/config changes through Git, rebuild with JDK 25, and start the previous distribution. No persistent schema migration is required. For the new distribution unzip build/distributions/koshkavach.zip into a disposable directory and run java -jar quarkus-run.jar. Verify /api/health, import counts, monthly spend, Viewer write rejection, and simulated delivery failure/replay. No production restore drill, RPO/RTO commitment or deployment has been performed. Human operators must set retention and durable recovery requirements before production.

Cloud follow-up: budgets, successful-alert markers/history, failed publishes and audits persist in DynamoDB. Reconstruct process-local reports from KAVACH_USAGE_S3_KEY after restart. Keep the canonical export current; other imported inputs are not automatically archived. SNS may redeliver around crash windows; consumers must deduplicate. See docs/LOCALSTACK.md for retained resources, single-instance limits and cloud rollback. No real AWS restoration/deployment drill was run.
