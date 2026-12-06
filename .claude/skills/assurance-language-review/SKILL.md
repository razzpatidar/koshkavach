---
name: assurance-language-review
description: Review Java, Kotlin, C/C++, Rust and Go language-specific correctness, interop, target compatibility and verification obligations. Use for ID-AL1/2 or risky cross-language work.
---

# Language assurance review

1. Read ID-SAS-001, PROFILES.md, LANGUAGE-SETUP.md and every applicable `docs/assurance/languages/*.md` profile. Identify actual toolchain, target, dependency locks, module levels and boundary contracts.
2. Identify language-specific failure modes and map them to requirements and tests. For FFI, serialization, concurrency and cross-language calls review ownership, lifetime, cancellation, error mapping, ABI and version compatibility.
3. Inspect actual build/check commands and CI target matrix. Confirm that static analysis and formatting fail on violations, tests exercise changed behavior, coverage metrics/thresholds match the standard, and the release artifact is built by the recorded run. No silent skips or fake evidence.
4. Execute applicable checks through configured commands and record observed outputs; report unavailable toolchains or unsupported targets/metrics. Use concurrency, test-quality, evidence-integrity, supply-chain and fault-injection specialists where relevant.
5. Report severity, file:line, requirement, concrete failure mode, test/fix and residual risk. Human review and signoff remain mandatory where the standard requires them.
