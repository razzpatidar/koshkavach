---
name: assurance-performance
description: Prevent critical service regressions under realistic load. Trigger for hot paths, threading, allocators, SQL queries, Minecraft tick performance, imports and large batch jobs.
---

# assurance-performance

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Define workload, baseline, hardware, SLOs and acceptable budgets before optimizing. Distinguish latency p50/p95/p99, throughput, memory, disk, and error rates.
2. Detect blocking Bukkit/Paper main/region thread operations, unbounded async work, N+1 queries, lock contention, inefficient serialization and expensive loops.
3. Run representative benchmark/load tests only in an isolated test environment; use controlled replay data without customer secrets.
4. Compare results to the same baseline and environment; preserve raw runs, warmup, variance and bottleneck evidence. Avoid declaring improvement from one noisy measurement.
5. For changes affecting operational safety, add resource budgets and regression tests/monitoring; document graceful degradation and overload limits.
6. Report exceeded budgets and uncertainty. Performance should not override fail-closed security or data integrity.
