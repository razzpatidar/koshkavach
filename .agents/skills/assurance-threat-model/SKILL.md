---
name: assurance-threat-model
description: Model threats and failure scenarios before implementing changes across security-relevant trust boundaries. Trigger for auth, permissions, payment, admin operations, network services, secret handling, or ID-AL1/2 changes.
---

# assurance-threat-model

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Inventory protected assets, authoritative state, entry points, privileges, dependencies, actors and explicit data flows. Classify components and assumptions.
2. Draw or describe trust boundaries for browser->API, proxy->backend, Minecraft node->Redis, application->database, OS->TPM, and operational administrators where applicable.
3. Apply STRIDE to each relevant boundary; enumerate spoofing, tampering, repudiation, information disclosure, denial of service, and privilege escalation, including insider misuse and replay.
4. Describe attack preconditions, impact, mitigations, validation method, residual risk and corresponding `SEC-*` or `DERIVED-*` requirements. Verify authorization is enforced at the server-side decision point.
5. Design negative tests for denied access, stale credentials, fail-closed dependencies, injection, replay and diagnostic exposure; never execute exploitation against external or production systems without authorization.
6. Update `docs/assurance/project/threat-model.md` and traceability. Distinguish tested facts, assumptions, and open threats; escalate unacceptable residual risk to the human owner.
