# Harness metadata format

`assurance/config.json`:

- `schema`: integer 1; `project`, `release_owner`, build/runtime/configuration metadata are manually set.
- `modules`: array of `{id, level, paths, integration_required, security_sensitive, mutation_sensitive, branch_coverage_min}`. `paths` are repository-relative source globs. Modules may be scoped as narrowly as a Java/Kotlin package, C++ library, Cargo crate or Go package. See `LANGUAGE-SETUP.md`.
- `checks`: fixed names `build`, `format`, `static`, `unit`, `integration`, `coverage`, `dependency`, `test_quality`, `mutation`, `fault` to argv arrays. Example: `["./gradlew", "test"]`. Commands run at repository root, without shell expansion, in this order. All outputs are captured under `artifacts/assurance-runs`. An empty array is NOT CONFIGURED.
- `build_artifacts`: an array of **exact, project-relative file paths** (no globs) for release candidates produced/refreshed by the configured `build` step, e.g. `["build/libs/app.jar"]`. For ID-AL1/2 releases this cannot be empty; `assurance.py run` records hash/size and checks that each output changed during the build. `assurance.py release` checks that `--artifact` is one of these exact, unchanged files. Reproducible builds that write a new identical file remain accepted when the modification timestamp changes; a stale untouched output is blocked.
- `test_quality`, `mutation`, and `fault` are optional specialist check commands. When configured their failure blocks a run; when left `[]` the harness makes **no** claim these procedures ran. A `test_quality` command is recommended on ID-AL1.
- `branch_coverage_min`: null or 0..100; actual enforcement is delegated to the configured coverage tool. Configure actual branch metric enforcement in the relevant tool, not just numbers in JSON. Statement/line/region coverage is not branch coverage.

`assurance/requirements.json`:

```json
{"requirements":[{"id":"REQ-CHECKOUT-001","module":"CHECKOUT","owner":"Checkout lead","shall":"The system shall reject orders that exceed available stock."}]}
```

`assurance/traceability.json`:

```json
{"traceability":[{"requirement":"REQ-CHECKOUT-001","implementation":["src/main/java/example/CheckoutService.java"],"tests":["src/test/java/example/CheckoutServiceTest.java"],"evidence":["run:unit","run:integration"],"status":"verified"}]}
```

For `pr`/`release`, all paths must exist, test files must contain the requirement identifier, and each `run:step` must correspond to a successful verification run. Use `planned` and `implemented` status during early development, but the merge/release gate requires `verified` for critical requirements. `evidence` also accepts project-relative files.

`assurance/approvals.json`:

```json
{"approvals":[{"module":"CHECKOUT","type":"code-review","reviewer":"Human reviewer name","approved_at":"2026-10-16T12:00:00Z","human":true,"reference":"Gitea PR #42","reviewed_scope_sha256":"64-character fingerprint from assurance.py fingerprint"}]}
```

Manual approval data is an attestation, not identity proof. Protect it with repository permissions and review policy. For deployment integrity, use protected branches and build artifact signing outside this scaffold.

`assurance/waivers.json`:

```json
{"waivers":[{"id":"WAIVER-2026-0001","scope":"DOC_DRAFT:CHECKOUT","reason":"Document delayed pending formal review","risk":"Reviewer may miss documented recovery step","expires":"2026-11-16","follow_up":"Finish operational review before production","approved_by":"Human authority"}]}
```

Only exact `CODE:where` scopes apply; an expired or incomplete waiver fails closed. Never use waivers as a way to conceal failed build/test runs, missing requirements or configuration.

The `run.json` manifest uses **schema 2**. Existing recorded schema-1 runs must be regenerated. It includes pre/post source/build/assurance fingerprints, log SHA-256 hashes and an artifact manifest captured when the `build` step succeeds. Any edit to a build descriptor, lockfile, CI/workflow configuration or assurance gate code invalidates the old run and human review fingerprint. The scaffold cannot validate semantic test effectiveness or whether a log/manifest was fabricated outside a trusted CI environment.

Approval attestations must match the source fingerprint printed by `python3 tools/assurance.py fingerprint`; it covers project config, requirements, traceability, source, mapped test files, test trees, explicitly owned non-source inputs and project assurance docs, but not approval entries. It also includes common build inputs, dependency locks, CI definitions and harness policy files. Update human sign-off after these change. A passing verification run must carry the same fingerprint.
