# Specialized assurance skill catalog

These **15 additional skills** are mirrored byte-for-byte in `.claude/skills/` and `.agents/skills/`. They extend the five existing workflow skills (plan/implement/review/release/incident). Use them based on the **affected behavior and ID-AL**, not by running every skill on every cosmetic change.

| Skill | Suggested activation | Expected result |
| --- | --- | --- |
| `assurance-language-review` | ID-AL1/2 language-specific or cross-language changes | Toolchain, language failure modes, interop and real verification evidence |
| `assurance-evidence-integrity` | Every ID-AL1/2 release, build/dependency/CI changes | Validated scope, test logs and artifact-to-run binding |
| `assurance-test-quality` | ID-AL1/2 requirements, coverage and tests | Assertion audit, mutation survivors, test gaps |
| `assurance-threat-model` | Auth, admin, payments, network/secret boundaries | STRIDE threats and `SEC-*`/`DERIVED-*` mappings |
| `assurance-concurrency` | Async jobs, Redis, rewards, payments, shared state | Interleavings, race invariants, concurrency tests |
| `assurance-database-integrity` | Schema/migration/transaction changes | Constraint, isolation and recovery analysis |
| `assurance-fault-injection` | External dependencies and critical failure modes | Failure matrix and observable recovery test results |
| `assurance-property-testing` | Parsers, arithmetic, state machines | Properties, generators, minimized counterexamples |
| `assurance-api-contracts` | REST/Protobuf/Redis packet/webhook changes | Compatibility and consumer/provider contract tests |
| `assurance-supply-chain` | Dependencies, images, build tools | Lock, advisory and optional SBOM review |
| `assurance-cryptography` | TPM, SQLCipher, keys, tokens, crypto | Secret/key lifecycle and recovery tests |
| `assurance-performance` | Hot paths, batch jobs, thread changes | Measured baseline, budget and regression analysis |
| `assurance-operational-recovery` | ID-AL1/2 releases, backups, migrations | Tested restore/rollback plan and operational runbook |
| `assurance-web-security` | Web/JS/browser or API boundary changes | Server-side auth and browser attack-surface review |
| `assurance-minecraft-platform` | Bukkit/Paper/Folia/Velocity logic | Scheduler/compatibility/distributed state verification |

## Selection policy

1. Start with the core workflow skill: `assurance-plan`, then `assurance-implement`, `assurance-review` or `assurance-release` for the task phase.
2. Classify impacted code at ID-AL1..4; inspect changed paths, data flow and failure impacts before selecting specialists.
3. At ID-AL1/2, always consider `assurance-evidence-integrity` and `assurance-test-quality`, and activate each relevant threat, concurrency, database, API or operational skill. At ID-AL3, apply the specialist only if complexity or risk justifies it; ID-AL4 cosmetic changes remain lightweight.
4. Record which specialist procedures ran, which were not applicable, observed evidence and unresolved risks. An agent's selection is **not** a deterministic CI gate and is never human release approval.
5. For independent review, use a separate read-only review agent when possible. An agent cannot self-attest or satisfy the manual human approval requirement in ID-SAS-001.

## Deterministic enforcement vs. specialist reasoning

`tools/assurance.py` now fingerprints common build/dependency manifests, CI configs and harness policy in addition to source/tests; checks log hashes and scope changes during verification; and ties configured `build_artifacts` to the build step and release file. These controls improve traceability but **cannot prove** that the build runner, logs or agent-workspace files were not falsified. Use trusted CI, branch protection, independently controlled reviewer approvals, and artifact signing/attestation where required.

Optional check command keys: `test_quality`, `mutation` and `fault`. They are `NOT_CONFIGURED` until explicitly set to real argv commands. Their failure blocks the run if configured. `test_quality` is recommended for ID-AL1, while the standard itself does not mandate any particular mutation score. For `build_artifacts` list exact project-relative file paths, e.g. `build/libs/my-app.jar`, that the build command writes or refreshes. The release path must match one of these recorded outputs byte-for-byte.

Suggested output templates: `docs/assurance/project/failure-matrix.md` (fault scenarios, assertions, observed results) and `docs/assurance/project/test-quality-review.md` (requirement-to-assertion mapping, mutation survivors, manual reviews). These are **not** treated as completed evidence merely because the template files exist.

Starter templates are in `docs/assurance/templates/FAILURE-MATRIX.md` and `docs/assurance/templates/TEST-QUALITY-REVIEW.md`. Copy and complete these only when their procedures apply.
