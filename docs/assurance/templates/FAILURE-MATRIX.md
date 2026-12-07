# Failure-injection matrix — template

Project / module:
Assurance level:
Applicable requirements:
Test environment (must not be production):
Operator / reviewer:
Date:

| Scenario ID | Requirement | Injected failure | Expected invariant and observable result | Test/command | Observed evidence | Result / follow-up |
| --- | --- | --- | --- | --- | --- | --- |
| FAIL-001 | DERIVED-... | Dependency timeout | No duplicate mutation; actionable error | Not run | Not captured | NOT VERIFIED |

## Safety constraints

- Use isolated infrastructure, synthetic or sanitized data, and explicit approval for disruption.
- Capture logs without credentials or personal data.
- Record cleanup, state reconciliation, and post-test recovery.
- An unrun scenario must remain NOT VERIFIED, never PASS.

## Remaining risks / waivers

No risk acceptance is implied by completing this template. Critical waivers require authorized human approval under ID-SAS-001.
