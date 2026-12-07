---
name: assurance-web-security
description: Review frontend/browser and web-server boundaries for security. Trigger for HTML/CSS/JS, sessions, authentication, forms, admin dashboards, user-generated content and API gateways.
---

# assurance-web-security

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Identify untrusted input/sinks and the real server-side authorization decision; static UI checks never replace backend access control.
2. Review XSS (including DOM sinks/templates), CSRF, SSRF, CORS, CSP, clickjacking, cookie flags, session fixation, open redirects, file upload and path traversal according to actual architecture.
3. Verify secrets are not bundled into client code, private endpoints are protected, diagnostic responses are sanitized, and sensitive browser state has justified storage/lifetime.
4. Add negative tests for unauthorized access, malicious payload rendering, bad origins, invalid sessions and upload restrictions; use safe local fixtures, not live target exploitation.
5. Check input encoding/output context, dependency risks, headers and cache behavior; produce a threat-boundary finding list with `SEC-*` requirements.
6. Escalate cross-tenant leakage or authorization bypass as ID-AL1 regardless of apparent cosmetic UI scope.
