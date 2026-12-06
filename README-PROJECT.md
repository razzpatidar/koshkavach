# KoshKavach (Cost Watch)

Serverless-ready cloud budget guardian in Kotlin + Quarkus (Java 25), built for AWS Archathon 2026 (`PS-05`).

## One-command start

Windows (local demo in PowerShell):

```powershell
.\start.ps1 -DemoAuth
```

macOS / Linux:

```bash
bash ./start.sh --demo-auth
```

This single command detects JDK 25, builds Quarkus if needed, boots with ZGC + Compact Object Headers, preloads the early-month demo story, and opens **http://127.0.0.1:8080**.

Optional flags: `-Test` (`--test`) runs all tests before starting, `-Clean` (`--clean`) starts empty without demo data, `-UsageFile <path>` (`--file <path>`) loads a CSV/JSONL file on startup.

## Local Prototype to AWS Architecture Mapping

| Local Prototype Component | Proposed AWS Production Service | Purpose |
| :--- | :--- | :--- |
| `AccessPolicy` + `RoleFilter` (server-owned bearer credentials) | **API Gateway + Cognito User Pool** | JWT group checks (`Admin` writes budgets/replays, `Viewer` reads reports) |
| `CostWatchResource` (Quarkus REST, Java 25) | **Governance Lambda (Quarkus + SnapStart)** | Budget CRUD, presigned upload handling, breach and audit queries |
| `UsageParser` (`kotlinx.serialization` + `commons-csv`) | **S3 Usage Bucket (CSV/JSONL)** | Parallel chunked stream ingestion of raw usage exports |
| `CheckService` (`@Scheduled`) + `CostWatchEngine` | **EventBridge Scheduler + Evaluator Lambda** | Periodic budget threshold checks (`WARN` 80% / `CRITICAL` 100%) and spike detection |
| `Ledger` + `InMemory*Store` | **DynamoDB (`Budgets` & `Breaches` tables)** | Conditional puts (`attribute_not_exists`) for one-alert-per-severity-per-month dedup and audit history |
| `AlertSink` + `InMemoryDeadLetterStore` + `/api/dlq/replay` | **SNS + SQS DLQ + CloudWatch** | Severity notifications, dead-letter capture on delivery failure, and replay |

## Configuration

| Environment variable | Default | Purpose |
| :--- | :--- | :--- |
| `KAVACH_HOST` | `127.0.0.1` | Bind host |
| `KAVACH_PORT` | `8080` | HTTP port |
| `KAVACH_CHECK_EVERY_SECONDS` | `15` | Scheduled check interval |
| `KAVACH_USAGE_FILE` | unset | Optional CSV or JSONL file loaded on startup |
| `KAVACH_DATA_DIR` | unset | Optional directory jail for `/api/ingest/file` |
| `KAVACH_AUTO_DEMO` | `false` | Preload early-month demo data on startup |

## Generate synthetic CSV or JSONL test files

```bash
python tools/make_usage_data.py --size-mb 50 --format csv --out usage.csv
python tools/make_usage_data.py --size-mb 50 --format jsonl --out usage.jsonl
```

## Authentication

API access now requires server-configured Admin/Viewer bearer tokens. For the local demo use `bash ./start.sh --demo-auth` or `.\start.ps1 -DemoAuth`; demo authentication requires a loopback bind. See [authentication setup](docs/assurance/project/authentication.md) for secure token configuration and rotation.

## AWS and LocalStack

Use `bash ./start.sh --backend localstack --demo-auth` (PowerShell: `-Backend localstack -DemoAuth`) after starting/provisioning the emulator. See [LocalStack and AWS guide](docs/LOCALSTACK.md) for Compose, S3 ingestion, durable DynamoDB stores, SNS/SQS verification and the AWS container deployment path. Real AWS deployment is a separate reviewed operator action.
