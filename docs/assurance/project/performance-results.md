# Local performance measurements

Status: Draft — agent observations; human performance review pending.

Baseline: starting Git commit b9f3738f9fa5be3d80352cc11eea92efa0e268d6, isolated at artifacts/baseline with the identical PerformanceTest. Optimized: optimization-task working tree before the subsequent AWS-adapter/identifier-bound changes, using :core:benchmark with JaCoCo disabled only for that separate task. Baseline uses the original uninstrumented test task. Both use JDK 25 on Linux x86_64, 11th Gen Intel(R) Core(TM) i5-11600K @ 3.90GHz, 12 logical CPUs. No customer data, production service or portable SLO.

Fixed workload and warmup are in verification-plan.md and PerformanceTest.kt. Results are milliseconds per sample:

| Workload | Baseline median | Optimized median |
| --- | ---: | ---: |
| 20 unchanged ledger snapshots (3,000 projects, 1,000 services) | 63.6768 | 0.0163 |
| 100,000 valid CSV rows, sequential ingestion | 40.6998 | 38.9451 |

Raw snapshot baseline: [103.361055, 75.653454, 61.772746, 58.75204, 68.89077, 63.67681, 59.666733]

Raw snapshot optimized: [7.019286, 0.01177, 0.011616, 0.011051, 0.018979, 0.02003, 0.016347]

Raw CSV baseline: [42.885603, 41.10041, 39.846518, 40.248017, 40.699833]

Raw CSV optimized: [54.086232, 53.486313, 38.945135, 38.703266, 38.500525]

Snapshot reuse removes repeated allocation/sorting work in this unchanged-data workload. This does not measure first-snapshot or concurrent p95/p99 latency. CSV samples overlap and exhibit JIT/GC variance; no reliable throughput improvement is claimed. The CSV change removes a chunk concatenation and the buffered UsageRecord list on the ledger path. Sparse counters remove project-by-global-service array allocation, but retained heap was not separately profiled. Changed-month/low-cardinality performance and peak memory need broader load measurements before setting production budgets.

Reproduce optimized measurements: JAVA_HOME=/path/to/jdk25 bash ./gradlew :core:benchmark. Raw XML/logs are local generated artifacts and are not protected CI attestations. Automated correctness verification remains instrumented and is recorded separately by assurance.py run.
