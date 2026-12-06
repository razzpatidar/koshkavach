# KoshKavach (Cost Watch)

Serverless-ready cloud budget guardian in Kotlin + Quarkus (Java 25), built for AWS Archathon 2026 (`PS-05`).

## One-command start

Windows (double-click `start.bat` or run in PowerShell):

```powershell
.\start.ps1
```

macOS / Linux:

```bash
./start.sh
```

This single command detects JDK 25, builds Quarkus if needed, boots with ZGC + Compact Object Headers, preloads the early-month demo story, and opens **http://127.0.0.1:8080**.

Optional flags: `-Test` (`--test`) runs all tests before starting, `-Clean` (`--clean`) starts empty without demo data, `-UsageFile <path>` (`--file <path>`) loads a CSV/JSONL file on startup.

## Local Prototype to AWS Architecture Mapping

| Local Prototype Component | Proposed AWS Production Service | Purpose |
| :--- | :--- | :--- |
| `RoleFilter` (`X-Kavach-Role: Admin \| Viewer`) | **API Gateway + Cognito User Pool** | JWT group checks (`Admin` writes budgets/replays, `Viewer` reads reports) |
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
| `KAVACH_CHECK_EVERY_SECONDS` | `30` | Scheduled check interval |
| `KAVACH_USAGE_FILE` | unset | Optional CSV or JSONL file loaded on startup |
| `KAVACH_DATA_DIR` | unset | Optional directory jail for `/api/ingest/file` |
| `KAVACH_AUTO_DEMO` | `false` | Preload early-month demo data on startup |

## Generate synthetic CSV or JSONL test files

```bash
python tools/make_usage_data.py --size-mb 50 --format csv --out usage.csv
python tools/make_usage_data.py --size-mb 50 --format jsonl --out usage.jsonl
```
