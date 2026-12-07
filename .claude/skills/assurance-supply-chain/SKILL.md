---
name: assurance-supply-chain
description: Assess third-party dependency and build delivery integrity. Trigger for dependency additions/updates, container images, build tooling changes and critical releases.
---

# assurance-supply-chain

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Inventory direct and transitive packages, repositories, build plugins, container base images and native binaries. Record versions/locks and expected sources.
2. Validate dependency locks and hashes; check advisories using locally configured tools (OSV, Dependency-Check, Trivy, osv-scanner, cargo-audit, npm audit, etc.). A scan is evidence of assessment, not a guarantee of no vulnerabilities.
3. Review update risks, license obligations, abandoned dependencies and unnecessary permissions or build-script execution. Protect CI credentials and avoid pulling untrusted code into a privileged runner.
4. Produce SBOM when configured (CycloneDX/SPDX) and associate it with artifact digest and commit; document applicable vulnerability decisions.
5. Recommend pinned images, verified downloads and trusted CI provenance/signing where practical, without claiming local editable metadata is cryptographically authoritative.
6. Configure `checks.dependency` to invoke a real scanner; block or escalate critical vulnerabilities according to project risk and human policy.
