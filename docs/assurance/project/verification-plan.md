# Verification plan

Status: Draft — human review pending.

Run python3 tools/assurance.py run with JDK 25 available (set JAVA_HOME where needed). Actual commands live in tools/project_checks.py. Build recompiles and creates build/distributions/koshkavach.zip. Format checks Git diff and source whitespace, not ktlint style. Static checks enforce Kotlin compiler warnings as errors and JS/Python syntax, not Detekt/security analysis. Unit runs JVM tests, six Node dashboard behavior tests and the Python harness tests. Integration explicitly reruns ApiTest over local Quarkus HTTP. Coverage generates JaCoCo XML/HTML branch reports for both modules; no owner-approved branch threshold exists, so branch_coverage_min remains null and coverage needs human interpretation.

Regression scenarios: immutable/cached/changed-month snapshots; concurrent merge/read consistency; seeded sparse-service remapping; multiple chunk sizes and parallel CSV equivalence; malformed quotes without double counting; interruption/rejected executor; budget/reset invalidation; DLQ outage/retry/recovery and alert ordering; captured report/revision consistency; active progress vs notification updates; single-flight, stale month and logout responses; exact-version/wrong-version/static cache headers; additive progress contract.

PerformanceTest has a fixed 3,000-project/1,000-service workload (9,000 rows, three services/project), five snapshot warmups, seven batches of 20 unchanged snapshots, and 100,000-row CSV imports (two warmups/five samples). Baseline checkout is artifacts/baseline from the starting Git HEAD with the identical benchmark. Both use the same JDK/machine. Timings are observations; no latency SLO or p99 claim is invented. No customer data or production load.

Not configured/run: vulnerability scanner, mutation tool, dedicated fault-injection runner, ktlint/Detekt, cross-platform launcher matrix or browser visual inspection. Tests include local simulated delivery outages and cancellation, which do not constitute a production recovery drill.

Final review also added a controlled mutation-during-flag-read regression: responses/ETags capture mutationVersion before reading dependent flags so progress polling cannot pin old flags to a new revision.

Authentication verification includes real Quarkus profiles with configured credentials and no credentials. Name-bound routing is exercised with unauthenticated matrix-parameter URL variants. AccessPolicy tests cover explicit loopback demos, invalid token configuration, key rotation, and forged role headers. Browser sign-in tests check the server-selected role, in-memory-only credential storage and logout clearing.

AWS verification: :app:localstackTest is separate from ordinary app tests, fails when unavailable, creates isolated resources from the actual CloudFormation template and removes only its own fixtures. It checks pagination, precision, long Unicode keys, conditional/concurrent updates, SNS-to-SQS recovery, actual packaged-app S3 ingestion and process restart replay. :app:faultTest injects an isolated HTTP 503 database failure. App JaCoCo reporting merges regular and LocalStack execution data. Integration and coverage therefore require a running LocalStack instance. Docker build/smoke is also exercised locally; no real AWS deployment is run.
