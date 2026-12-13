# KoshKavach (Cost Watch)

A small tool that watches cloud spend for each project and warns the team when a project gets close to, or goes over, its budget. Built in Kotlin and Quarkus (Java 25) for the AWS Archathon 2026, problem statement 5 (Cloud Resource Cost Watch). It did not win, and we are keeping it here as it is.

## What it does

You load a usage file (CSV or JSON lines). The app adds up spend per project and compares it with that project's budget. At 80% it raises a warning, at 100% a critical alert. Each project gets one alert per level per month, so the same alert does not repeat every time the check runs. If sending an alert fails, it goes to a dead-letter list and is retried on the next check, or you can replay it by hand. There are two roles: admins can change budgets, load data and replay failed alerts, and viewers can only read.

## What works and what does not

Works today, on one computer:

- Loading usage files, adding up spend per project, budget checks and spike checks
- One alert per project, month and level
- Retry and manual replay of failed alerts
- Admin and viewer roles with bearer tokens
- A plain in-memory mode, and a LocalStack mode that stands in for S3, DynamoDB, SNS and SQS

Planned, not built:

- Lambda, EventBridge Scheduler, API Gateway and Cognito
- Presigned S3 uploads, real email alerts, an SQS dead-letter queue and CloudWatch alarms

Right now the check runs on a timer inside the app, and login uses simple tokens. The slides we presented described the AWS design, so please read the table below as a proposal.

## Run it

You need JDK 25. The first run downloads Gradle and dependencies, so you need internet once.

Windows (PowerShell):

```powershell
.\start.ps1 -DemoAuth
```

macOS or Linux:

```bash
bash ./start.sh --demo-auth
```

This builds the app if needed, loads a demo story, and opens http://127.0.0.1:8080. On the login page click the admin or viewer button. Demo login only works on your own machine. If an old copy is still running, stop it first, or the script will reuse it and ignore your flags.

Optional flags: `-Test` (`--test`) runs the tests first, `-Clean` (`--clean`) starts with no data, `-UsageFile <path>` (`--file <path>`) loads a file on startup.

To use your own tokens instead of demo mode, set `KAVACH_ADMIN_TOKEN` and `KAVACH_VIEWER_TOKEN` before starting. Each needs at least 32 characters with no spaces. More in [authentication setup](docs/assurance/project/authentication.md).

For the LocalStack mode you need Docker and a LocalStack auth token (set `LOCALSTACK_AUTH_TOKEN` in your shell; newer LocalStack releases require one). Start the emulator with `docker compose -f compose.localstack.yaml up -d --wait localstack`, then run `bash ./start.sh --backend localstack --demo-auth` (PowerShell: `-Backend localstack -DemoAuth`). In this mode the demo data is not preloaded, and budgets, alerts and failed deliveries are stored in DynamoDB. See the [LocalStack guide](docs/LOCALSTACK.md).

## Usage file format

The simple format has a date, a project, a service and a cost. The parser also understands the column names used by AWS billing exports and the FinOps FOCUS format. If the file has a project tag column, that becomes the project. Otherwise the account ID or account name is used. Refunds and credits (negative costs) are skipped.

The billing column support was added late and has only been tried on a cut-down copy of the public FOCUS sample data from the FinOps Foundation, with made-up project names. It has not been checked against a real AWS export.

To make your own test files:

```bash
python tools/make_usage_data.py --size-mb 50 --format csv --out usage.csv
python tools/make_usage_data.py --size-mb 50 --format jsonl --out usage.jsonl
```

## How the prototype maps to AWS (proposed)

| Prototype part | Proposed AWS service | Why |
| :--- | :--- | :--- |
| `AccessPolicy` and `RoleFilter` | API Gateway and Cognito | Token checks and Admin / Viewer groups |
| `CostWatchResource` (Quarkus REST) | Governance Lambda | Budgets, reports and audit queries without a server |
| `UsageParser` | S3 usage bucket | Raw usage files, read in chunks |
| `CheckService` and `CostWatchEngine` | EventBridge Scheduler and Evaluator Lambda | Run the checks every few hours and only pay when they run |
| `Ledger` and the stores | DynamoDB (Budgets and Breaches) | Conditional writes keep alerts to one per level per month |
| `AlertSink`, dead-letter store, `/api/dlq/replay` | SNS, SQS dead-letter queue, CloudWatch | Send alerts, keep failed ones, raise alarms |

The only infrastructure written as code today is `infra/aws/resources.yaml` (CloudFormation) for S3, DynamoDB, SNS, SQS and one IAM role.

## Configuration

| Variable | Default | Purpose |
| :--- | :--- | :--- |
| `KAVACH_HOST` | `127.0.0.1` | Host to bind to |
| `KAVACH_PORT` | `8080` | HTTP port |
| `KAVACH_CHECK_EVERY_SECONDS` | `15` | How often the check runs locally |
| `KAVACH_USAGE_FILE` | unset | File to load on startup |
| `KAVACH_DATA_DIR` | unset | Folder the file-load endpoint is allowed to read from |
| `KAVACH_AUTO_DEMO` | `false` | Load the demo data on startup |

## Project layout

- `core` holds the rules: budgets, totals, spike checks, alert dedup and the file parser
- `app` holds the web API and the pages
- `infra` holds the CloudFormation and LocalStack setup
- `tools` holds the test data generator

## Known limits

- In the default mode, usage data is kept in memory and is lost on restart
- It runs as one process, and checks run one at a time, so it does not scale out
- It has not been load tested
- Run the tests yourself before trusting any change: `.\start.ps1 -Test` or `bash ./start.sh --test`

## Status

A hackathon prototype. It is not production ready, and we would not run it on a real company's data yet. We used AI coding tools while building it, and we reviewed and edited the code ourselves, but that does not mean it is free of mistakes.
