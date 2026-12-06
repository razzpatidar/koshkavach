# Verification notes

Status: Draft — recorded-run results to be assessed by humans.

See the generated artifacts/assurance-runs/<timestamp>/run.json and logs for exact commands, exit codes, source fingerprints, log hashes and runtime ZIP hash. Do not edit manifests to force success. The run must be repeated after any source/build/requirement changes. tests/test_assurance.py exercises missing evidence, stale inputs, artifact binding and other fail-closed harness cases; it does not establish application security.

A local run is agent-workspace evidence, not trusted CI attestation. Final uncommitted and untracked inputs deliberately block the PR gate until the owner reviews/commits them and repeats verification. Release also requires actual human approvals and security acceptance of SEC-AUTH-001. No approval entries or waivers were added. Performance results and coverage are documented separately after observation.

Direct pre-run checks observed 52 core JVM tests, 18 app JVM tests, six Node behavior tests and 16 Python harness tests passing. JaCoCo reports were generated. An existing harness self-test assumed the real project remained unconfigured; its temporary fixture now explicitly creates an unconfigured project and retains its fail-closed assertions. No checks were disabled to address this fixture failure.

AWS follow-up verification replaces the earlier counts/run with a new recorded run covering new unit and emulator checks. Integration/coverage include the dedicated LocalStack suite; fault uses its own test report rather than overwriting unit reports. Configuration and source changes invalidate prior recorded runs. See aws-review.md and artifacts for final observations.

Final direct AWS checks observed 54 core tests, 26 ordinary app tests, five LocalStack integration scenarios and the dedicated HTTP-503 fault scenario passing. The bootstrap hook was also run twice against an isolated stack: create and repeat/no-change both succeeded, followed by deletion of only the fixture resources. Fresh Compose startup with a new license token was not run; Compose syntax and the actual hook/template were exercised separately against the existing licensed local emulator. Final source is reverified by the recorded harness run.

The final combined JaCoCo report reads explicit test.exec/localstackTest.exec files; a failed earlier merge attempt remains in its original run log and was not suppressed. A host launcher smoke test deliberately inherited Java 21 and an AWS profile/endpoint, then verified JDK-25 selection and an explicit offline-memory startup. Docker base images are pinned to verified registry digests; final container runtime results are kept in generated evidence.
