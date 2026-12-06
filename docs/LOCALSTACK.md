# LocalStack and AWS

Host launchers require JDK 25. The Unix launcher selects an installed JDK 25 even if PATH still points to Java 21; on Windows set JAVA_HOME to JDK 25.

Stop any previous application process before switching backends; the launcher selects the matching named Quarkus profile.

The `memory` backend keeps the original offline behavior. `localstack` and `aws` use the **same AWS SDK v2 adapters**:

| Component | Service |
| --- | --- |
| Usage input | S3 GET stream from a configured bucket |
| Budgets, alert dedup/history, failed delivery records, audit | DynamoDB table with `pk`/`sk` string keys |
| Alert delivery | SNS topic |
| Observable local notifications | SNS subscription to SQS |

SQS is the notification subscriber; failed **application publishes** remain in the durable DynamoDB DLQ for `/api/dlq/replay`. It is not an SNS subscription dead-letter queue. No Lambda, Cognito, automatic S3 event consumer or exactly-once delivery is claimed.

## Start a fresh local emulator

Docker and Compose are required. Supply your `LOCALSTACK_AUTH_TOKEN` through your shell/secret manager; never commit it. Current LocalStack releases require a licensed auth token ([LocalStack documentation](https://docs.localstack.cloud/aws/getting-started/auth-token/)).

```bash
docker compose -f compose.localstack.yaml up -d --wait localstack
bash ./start.sh --backend localstack --demo-auth
```

PowerShell host application:

```powershell
.\start.ps1 -Backend localstack -DemoAuth
```

The init hook deploys `infra/aws/resources.yaml` as the `koshkavach` stack. It is idempotent and waits for infrastructure readiness. The emulator persists its state in the named Compose volume. Only port 4566 on loopback is exposed; set `LOCALSTACK_PORT` to avoid an existing service. For a different port, also set `KAVACH_AWS_ENDPOINT` when starting the host app.

For an emulator you already run, provision the same CloudFormation template there using its local CLI/endpoint, then set `KAVACH_AWS_ENDPOINT` to its URL. No license token is sent by the application: local mode signs requests with fixed dummy `test` credentials and uses path-style S3. The LocalStack **license token** belongs only to its container.

To run the app in Docker too, supply independent strong `KAVACH_ADMIN_TOKEN` and `KAVACH_VIEWER_TOKEN` via the environment and run:

```bash
docker compose -f compose.localstack.yaml --profile app up -d --build
```

The container binds its internal interface and uses real token authentication; loopback-only demo authentication is deliberately disabled. Open http://127.0.0.1:8080 and enter a configured token. With no tokens configured, protected APIs deny access. Do not expose the emulator or demo mode through a public tunnel.

## Ingest an object

Upload a CSV/JSONL export into the stack's `UsageBucket` using your local AWS CLI/SDK. The default local bucket is `koshkavach-usage-000000000000-us-east-1`. For example, from a running LocalStack container with the export mounted/copied into it:

```bash
awslocal s3 cp /path/to/usage.csv s3://koshkavach-usage-000000000000-us-east-1/exports/usage.csv
```

Use your REST client to send:

```http
POST /api/ingest/s3
Authorization: Bearer <configured-admin-token>
Content-Type: application/json

{"key":"exports/usage.csv","reset":true}
```

The configured bucket is fixed server-side. Viewer requests are forbidden. The response is `202`; poll `/api/ingest/status` for completion or error. Opening a missing/forbidden object fails before resetting the ledger. A later parse/connection failure can leave previously merged chunks, matching streaming file ingestion. Repeated `reset:false` imports are additive.

Set `KAVACH_USAGE_S3_KEY=exports/usage.csv` to rebuild the reporting ledger from that canonical export after startup/restart. Configure one startup source: local file **or** S3 key. Cloud launchers do not preload demo budgets/data.

## Configuration

| Variable | Purpose |
| --- | --- |
| `QUARKUS_PROFILE=localstack` | Emulator mode and default local resource names |
| `QUARKUS_PROFILE=aws` | AWS mode; resource names required, no application endpoint override |
| `KAVACH_BACKEND` | Explicit backend for the host launcher (`memory`, `localstack`, `aws`) |
| `AWS_IGNORE_CONFIGURED_ENDPOINT_URLS=true` | Required in AWS mode; ignores residual SDK environment/profile endpoint URLs; set by launcher/container |
| `AWS_REGION` | Region; default `us-east-1` |
| `KAVACH_AWS_ENDPOINT` | Emulator URL; forbidden by the application's AWS-mode settings |
| `KAVACH_STATE_TABLE` | DynamoDB table name |
| `KAVACH_USAGE_BUCKET` | Fixed S3 bucket |
| `KAVACH_ALERT_TOPIC_ARN` | SNS topic ARN |
| `KAVACH_USAGE_S3_KEY` | Optional canonical startup export |
| `KAVACH_ADMIN_TOKEN`, `KAVACH_VIEWER_TOKEN` | Strong, distinct API capability credentials |

SDK calls have a 15-second total timeout and 5-second attempt timeout. Failures propagate or enter the existing alert DLQ; they never switch to memory mode. Existing-memory tests and application startup do not contact AWS.

## Integration checks

With a working emulator:

```bash
JAVA_HOME=/path/to/jdk25 bash ./gradlew :app:localstackTest
# Different host endpoint:
bash ./gradlew :app:localstackTest -PlocalstackEndpoint=http://127.0.0.1:4567
```

The dedicated target fails if LocalStack is unavailable. It deploys the same CloudFormation template under a random prefix, exercises paginated reads/concurrent writes/SNS-to-SQS delivery, boots the packaged app, ingests S3 data, checks failure behavior and restarts with S3 replay. It deletes only its own resources. `:app:test` runs ordinary memory/API/configuration/fault tests; the assurance integration command also runs `localstackTest` and therefore requires LocalStack. `checks.fault` runs an isolated HTTP 503 database scenario, never an outage against a shared emulator.

## Run on AWS

Build `Dockerfile` and publish its image to your ECR repository through your normal reviewed release process. Deploy `infra/aws/resources.yaml` with a unique `ResourcePrefix` and `CAPABILITY_IAM`, then configure the application with the stack outputs and `QUARKUS_PROFILE=aws`. These deployment actions are **not** run by local startup or verification.

`infra/aws/task-definition.example.json` is an ECS/Fargate template: replace every `REPLACE_WITH_...` field, use the stack's application task role, and provide a separate ECS execution role for ECR/logs/Secrets Manager access. Configure a private service with **one task**, reviewed networking and a TLS ingress. Set `AWS_IGNORE_CONFIGURED_ENDPOINT_URLS=true` (required by AWS mode and already set by the container/launcher); this makes the SDK ignore residual `AWS_ENDPOINT_URL*`/profile endpoint settings. Keep `KAVACH_AWS_ENDPOINT` unset and do not provide dummy/static AWS credentials. The SDK uses the [default credentials chain](https://docs.aws.amazon.com/sdk-for-java/latest/developer-guide/credentials-chain.html), including the ECS task role. API tokens come from Secrets Manager through the task definition; no plaintext tokens are stored in the example.

The CloudFormation runtime role grants only the required table item operations, S3 reads from this bucket, and SNS publishes to this topic. The application cannot provision resources. Review deployment IAM, encryption/retention and network policies in your AWS account; LocalStack parity does not establish production security or service quotas.

## Operational limits and recovery

The ledger and latest reports remain process-local. DynamoDB persists budgets, alert dedup/history, failed publishes and audit records. Use a canonical S3 export and startup replay to recover spend reports. Uploading through the old HTTP/file routes does not automatically archive input to S3. Without an authoritative S3 source, those reports are lost on restart. This is **one-instance deployment support**, not distributed ledger storage or an autoscaling Lambda implementation.

SNS publish and DynamoDB recording are not a transaction. A crash/ambiguous network response between them can produce duplicate notifications; consumers must deduplicate using project/month/severity. DynamoDB's successful-alert record prevents subsequent normal checks/restarts from publishing the same severity again. Audit sequence allocation may leave gaps after interrupted writes; an audit-write failure is surfaced, not treated as success.

No automatic destructive retention is configured. Review audit/alert storage growth and retention policy before production. S3 and DynamoDB have CloudFormation retain policies; deleting a stack does not delete their data. `docker compose down` retains the named emulator volume; removing that volume erases the local mock cloud. Do not use a local-volume reset as a production recovery procedure.

Project identifiers are now limited consistently to 4,096 UTF-8 bytes and well-formed Unicode, including offline mode, so accepted identities fit the cloud notification/storage contracts. Oversized identifiers in imports are skipped and counted; invalid budget names are rejected. A separate encoded-payload guard rejects SNS messages over the template topic's default 256 KiB limit before calling the client.
