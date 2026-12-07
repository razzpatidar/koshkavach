# Insidious Development · Assurance Harness

A reusable, risk-based coding-agent harness based on **ID-SAS-001 v0.1 Draft**, with deterministic Python evidence gates and human sign-offs. It is **not** certification or a proof of correctness. Specific agent setup is in the root instruction file.

## Integrate into an existing repository

1. Back up existing agent instructions/config and **merge rather than overwrite** `.gitignore`, `.claude`, `.codex`, `.agents`, `CLAUDE.md` or `AGENTS.md`.
2. Copy harness contents to Git repository root. Python 3.10+ required for tooling. No Python packages required.
3. Read `docs/assurance/ID-SAS-001.md` and `docs/assurance/WORKFLOW.md`.
4. Edit `assurance/config.json`: real project name, **module-based** levels, source globs and exact build/test commands. `config.example.json` illustrates fields, not a ready-to-use deployment.
5. Fill `assurance/requirements.json` and `assurance/traceability.json` for ID-AL1/2. Source and test paths must exist; test files must reference requirement IDs.
6. Complete `docs/assurance/project` docs, with independently reviewed status, and record real human reviews in `assurance/approvals.json` for releases.
7. Configure exact `build_artifacts` outputs and optional `test_quality` / `mutation` / `fault` check commands where applicable. A critical release with no declared build artifact is BLOCKED. Commit review-scope changes first, then run `python3 tools/assurance.py doctor`, `python3 tools/assurance.py run`, then `python3 tools/assurance.py check --stage pr --run <RUN_PATH>`.
8. Install `ci/Jenkinsfile.assurance` or `ci/gitea-actions.assurance.yml` as appropriate, require its gate in branch protection, and retain artifacts.
9. To generate release evidence: `python3 tools/assurance.py release --artifact <binary> --version <version> --run <RUN_PATH>` (does **not** deploy).

A newly installed scaffold **intentionally fails** CI assurance gates until configured. An empty command is NOT CONFIGURED, never considered a pass. Waivers require human approval, risk description and expiry. The release command still creates a marked `BLOCKED` bundle when evidence is insufficient.

## Supported languages

Java, Kotlin, C/C++, Rust and Go share the same assurance engine. See [language setup](docs/assurance/LANGUAGE-SETUP.md), [domain profiles](docs/assurance/PROFILES.md) and `assurance/examples/` for language-specific starting configurations. For mixed-language projects, combine checks using reviewed CI wrappers. Templates are intentionally unconfigured, and ID-AL requirements remain unchanged.

## Targeted assurance skills

Fifteen mirrored Claude/Codex specialist skills complement the existing five workflow skills: evidence integrity, test quality, threat modeling, concurrency, database integrity, fault injection, property tests, API contracts, supply chain, cryptography, performance, operational recovery, web security Minecraft platform safety and language-specific review. See `docs/assurance/SKILL-CATALOG.md` for triggers and exact skill paths.

**Release integrity:** fingerprint covers common build/dependency files and CI/harness controls; each command log is hashed; verification checks that the reviewed scope stayed unchanged throughout the run; and `build_artifacts` are hashed when the build step completes. Release only accepts an exact declared output whose SHA-256 matches that verified run. Use a clean build and trusted CI. Local file hashes are not an independent supply-chain attestation.

## Operator quick reference

| Command | Purpose |
| --- | --- |
| `python3 tools/assurance.py fingerprint` | Hash current review scope for human attestations and stale-run detection |
| `python3 tools/assurance.py doctor` | Inspect incomplete config and requirement trace gaps |
| `python3 tools/assurance.py check --stage dev` | Metadata check while developing |
| `python3 tools/assurance.py run` | Execute configured build/format/static/unit/integration/coverage/dependency and optional test-quality/mutation/fault checks; write logs and run.json |
| `python3 tools/assurance.py check --stage pr --run PATH` | Verify critical requirements and test evidence before merge |
| `python3 tools/assurance.py check --stage release --run PATH` | Full docs/human attestations/provenance readiness check |
| `python3 tools/assurance.py release --artifact PATH --version V --run RUN_PATH` | Assemble evidence bundle, hash artifact, mark READY or BLOCKED |
| `python3 -m unittest discover -s tests -v` | Test harness implementation |

## Conventions

- Canonical ID-AL levels, as written in the attached standard: ID-AL1 critical, ID-AL2 high, ID-AL3 medium, ID-AL4 low.
- One machine-readable requirement has one trace row; `run:unit` etc. point to real passing steps in a matching, recorded run.
- A record in `approvals.json` is a human attestation **claim**; verify identity and authority via protected CI/PR policy.
- We do not infer compliance from a passing executable or code review performed only by an AI agent.
- Scripts cannot enforce semantic risk decisions, independent review, immutable approvals, or production rollout access; protect these externally.

For existing installations, read `UPGRADE-NOTES.md` (schema-2 runs and release artifact binding require migration). See `docs/assurance/SKILL-CATALOG.md`, `docs/assurance/SCHEMA.md`, `docs/assurance/PROFILES.md` and `docs/assurance/templates/`.
