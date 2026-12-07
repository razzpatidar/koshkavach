# Codex repository instructions

# Non-negotiable assurance contract (ID-SAS-001)

You are working under **Insidious Development Software Assurance Standard ID-SAS-001 v0.1 Draft**. Read `docs/assurance/ID-SAS-001.md` and `docs/assurance/WORKFLOW.md` and `docs/assurance/SKILL-CATALOG.md` when operating on assurance-significant code. This is an internal standard, NOT regulatory certification. Follow user requests and established project architecture without inventing facts.

**Classify the changed module** (`ID-AL1` critical, `ID-AL2` high, `ID-AL3` medium, `ID-AL4` low), choosing higher risk when uncertain. An entire repository need not be classified at the highest level. Do not silently downgrade critical code.

## Work loop

1. Inspect codebase, tests, `assurance/config.json`, requirements, traceability and existing changes. Do not overwrite unrelated changes or security config.
2. Identify feature/module, scope, authoritative source of truth, level, associated `REQ-*`/`DERIVED-*`/`SEC-*`/`DATA-*`/`OPS-*`, and acceptance criteria. Create testable derived requirements when new safety/security/recovery behavior emerges.
3. For ID-AL1/2 changes, make a concise risk-based plan: trust boundaries, threat/failure modes, concurrency/idempotency, transactions, compatibility/migrations, audit and rollback. For ID-AL4 cosmetics, stay lightweight.
4. Implement smallest correct change, with thin transport/UI/listener layers and testable domain/application services. Authorization and secrets handling **fail closed**. No client-authoritative permissions, price, inventory, identity, or financial state.
5. Add behavior and robustness tests named/traced to requirements. Cover duplicates, stale inputs, invalid bounds, failure and interruption scenarios. Update `assurance/requirements.json` and `assurance/traceability.json` as behavior changes.
6. Run the actual relevant tests. Use `python3 tools/assurance.py run` only after configuring real commands. For ID-AL1/2, then run `python3 tools/assurance.py check --stage pr --run <recorded run.json>`; report gaps without faking success.
7. Summarize what changed, affected requirement IDs, executed commands, observed results, uncovered risks and outstanding human approvals. Never say 'fully assured' or 'release ready' because code seems good.

## Targeted specialist skills

Use the matrix in `docs/assurance/SKILL-CATALOG.md` to invoke relevant skills for evidence integrity, test quality, threats, concurrency, database transactions, fault injection, property testing, API contracts, supply chain, cryptography, performance, operational recovery, web security and Minecraft thread/region safety. At ID-AL1/2 explicitly assess whether `assurance-evidence-integrity` and `assurance-test-quality` are needed. Specialized review findings **supplement** configured command output and human approvals; never forge results, claim a mutation test ran without running it, or auto-approve a release.

The release artifact must be an exact `build_artifacts` output recorded by the same verified `assurance.py run` execution, and build/dependency/CI inputs must be fingerprinted. Re-run verification after source/build/tooling changes.

## Strict prohibitions

- Never forge run output, test results, approvals, waivers, Git provenance, artifact hash or reviewers.
- Never mark yourself/another model as the approving human for critical code. Review by an AI is useful triage, NOT the manual approval required by the standard.
- Do not silently suppress failed tests or exceptions, skip checks, reduce coverage thresholds, introduce client-only authorization, or grant privilege on lookup failure.
- No unrequested destructive commands, credential access, public publish or production deployment. Ask for explicit authorization before irreversible actions. Hooks are only defense-in-depth.
- Never consider `[]` checks passing or placeholder docs complete; release gate must block if evidence is missing.

## Domain-specific review

Read `docs/assurance/PROFILES.md` and the relevant `docs/assurance/languages/` profiles before changing Java, Kotlin, C/C++, Rust or Go. For mixed-language changes apply every affected profile, including FFI, JVM interop, generated contracts and target-specific builds. Use the mirrored `assurance-language-review` skill for ID-AL1/2 language-specific review. Respect actual compiler/runtime versions, build tags, features, target OS/ABI and Minecraft platform baselines. Do not migrate language or architecture without user authorization. Use the project's real checks and enforced coverage thresholds; never substitute statement coverage for branch coverage or report an unconfigured check as passing. For Spring check transactions/idempotency; for Minecraft enforce server/region-thread safety; for retail/encrypted storage apply their domain profiles. See `docs/assurance/LANGUAGE-SETUP.md` for toolchain and CI configuration.

## Review severity

Findings list severity, file:line, affected requirement, failure scenario, reproduction/test, and an actionable fix. Flag every observed ID-AL1 issue. Separate verified facts from hypotheses and missing evidence. In a final response, include both tests run and tests not run.

## Humans and deployment

Release evidence is generated with `python3 tools/assurance.py release ...` but release/deployment only proceeds after a qualified human approval and protected external CI controls. For an incident, contain the issue and create `PR-YYYY-NNNN`, then regression test, review, traceability update and corrected release evidence.

## Codex-specific behavior

- Repository skills live in `.agents/skills/`. Explicitly use `$assurance-plan`, `$assurance-implement`, `$assurance-review`, `$assurance-release`, `$assurance-incident` and the specialists in `docs/assurance/SKILL-CATALOG.md` as appropriate.
- For focused review, use configured `requirements_auditor`, `security_reviewer`, `verification_auditor` roles where supported. They are agent assessments, not independent human approvals.
- `.codex/config.toml` requests workspace-write sandbox and on-request approvals; `.codex/hooks.json` adds a defense-in-depth pretool hook. Check project trust and verify hooks actually load in your Codex runtime.
