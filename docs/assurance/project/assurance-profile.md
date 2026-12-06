# Assurance profile

Status: Draft — human review pending.

CORE and APP are ID-AL2: imports, ledger totals, budget evaluation, alerts, and reset mutate operational cost state. Authoritative data is the synchronized in-memory Ledger plus server budget stores. These are a prototype, not a payment ledger. WEB is ID-AL1: the dashboard now handles access credentials and session establishment in the same script as non-authoritative display. BUILD is ID-AL2: compilation, packaging and verification affect delivered behavior. ACCESS is ID-AL1: AccessPolicy and RoleFilter authenticate server-configured bearer credentials and control administrative writes; mock identities require explicit loopback-only opt-in.

No component is downgraded to make a gate pass. Module ownership globs and real commands are in assurance/config.json. Human release owner and requirement ownership assignments remain pending. Runtime: JDK 25, Kotlin 2.5.0, Gradle 9.9.3. Tests also require Node and Python 3.10+. No database migration or external cloud integration is shipped here.

AWS is ID-AL2, security-sensitive operational persistence/external delivery. Its source is app/aws/**. Deployment and emulator infrastructure belong to BUILD. APP owns authenticated S3 ingestion; no privileges were relaxed. The original memory mode remains the default.
