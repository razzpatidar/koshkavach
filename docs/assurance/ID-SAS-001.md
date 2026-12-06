# Insidious Development Software Assurance Standard

**Document ID:** ID-SAS-001  
**Version:** 0.1 Draft  
**Owner:** Insidious Development  
**Status:** Internal Engineering Standard  
**Applies To:** Retail systems, Minecraft infrastructure, local encrypted tools, backend services, administrative tooling, and security-sensitive software developed or maintained by Insidious Development.

---

## 1. Purpose

The Insidious Development Software Assurance Standard exists to ensure that critical software behavior is designed, implemented, verified, released, and maintained with evidence proportional to the risk of failure.

This standard is inspired by high-assurance software practices used in safety-critical industries, including requirements traceability, objective evidence, controlled releases, defect analysis, verification independence, and disciplined configuration management.

This standard is not a claim of regulatory certification. It is an internal engineering discipline intended to reduce operational failures, security defects, financial loss, data corruption, and preventable production incidents.

The core principle is:

> Critical behavior must be explicitly specified, traceable to implementation, verified by tests or review, released with evidence, and protected against unsafe change.

---

## 2. Scope

This standard applies to all Insidious Development software where failure could cause one or more of the following:

- Financial loss.
- Unauthorized access.
- Data corruption.
- Loss of sensitive or regulated information.
- Operational disruption.
- Incorrect business decisions.
- Privilege escalation.
- Game economy abuse.
- Administrative misuse.
- Irrecoverable state loss.
- Loss of auditability.

Examples include, but are not limited to:

- E-commerce checkout systems.
- Inventory and stock systems.
- Payment webhook handling.
- Refund processing.
- Loyalty systems.
- Point-of-sale integrations.
- Administrative dashboards.
- Authentication and authorization systems.
- Minecraft permissions, grants, punishments, ranks, economy, crates, and reward delivery.
- Redis-backed distributed state synchronization.
- Local encrypted storage tools such as Lazarus.
- Software handling customer, employee, store, or operational data.

This standard does not require equal rigor for all code. Cosmetic UI changes, marketing pages, static product descriptions, and non-authoritative display logic do not require the same evidence as payment handling, authorization, or encrypted storage.

---

## 3. Definitions

### 3.1 Assurance Requirement

A written statement describing required system or software behavior. Requirements must be specific, testable, and uniquely identified.

Example:

```text
REQ-CHECKOUT-001
The system shall reject checkout when requested item quantity exceeds available sellable stock.
```

### 3.2 Derived Requirement

A requirement discovered during design or implementation that was not explicitly stated in the original feature request but is necessary for safe, secure, or correct behavior.

Example:

```text
DERIVED-PERM-001
A Redis outage shall not grant elevated permissions by default.
```

### 3.3 Traceability

The ability to map a requirement to its design, implementation, tests, reviews, and release evidence.

### 3.4 Objective Evidence

A reviewable artifact proving that a required activity happened. Examples include test results, code review records, migration logs, release notes, static analysis reports, and traceability matrices.

### 3.5 Critical Code

Code whose failure could cause security compromise, financial loss, data corruption, operational outage, privilege escalation, or irreversible state damage.

### 3.6 Authoritative State

The source of truth for business, security, inventory, financial, or permission decisions. Authoritative state must not be inferred from client-side state, cached display data, or untrusted input.

---

## 4. Assurance Levels

Insidious Development uses four internal assurance levels.

These levels determine the required planning, review, verification, and release evidence.

| Level | Name | Failure Impact | Example Areas |
|---|---|---|---|
| **ID-AL1** | Critical | Financial loss, sensitive data exposure, privilege escalation, irreversible corruption, major operational disruption | Payment handling, refunds, auth, admin permissions, encrypted storage, stock mutation, TPM key lifecycle |
| **ID-AL2** | High | Corrupt operational state, abuse potential, serious support burden, degraded security posture | Inventory writes, loyalty points, Minecraft grants/ranks/punishments, Redis sync, licensing |
| **ID-AL3** | Medium | Incorrect display, recoverable workflow issue, admin inconvenience | Search, reports, codebook display, non-authoritative dashboards |
| **ID-AL4** | Low | Cosmetic or low-impact issue | Marketing pages, layout tweaks, static descriptions, visual-only UI changes |

When uncertain, classify the component at the higher assurance level.

---

## 5. Required Evidence by Assurance Level

| Evidence / Activity | ID-AL1 | ID-AL2 | ID-AL3 | ID-AL4 |
|---|---:|---:|---:|---:|
| Written requirements | Required | Required | Recommended | Optional |
| Derived requirements tracking | Required | Required | Optional | Optional |
| Threat/failure analysis | Required | Required where relevant | Optional | Not required |
| Traceability matrix | Required | Required | Optional | Not required |
| Unit tests | Required | Required | Recommended | Optional |
| Integration tests | Required | Required where relevant | Recommended | Optional |
| Robustness/edge-case tests | Required | Required | Recommended | Optional |
| Transaction/idempotency review | Required where relevant | Required where relevant | Optional | Not required |
| Code review | Required | Required | Recommended | Optional |
| Security review | Required | Required if auth/data involved | Optional | Not required |
| Static analysis | Required | Recommended | Optional | Optional |
| Coverage review | Required | Recommended | Optional | Not required |
| Release checklist | Required | Required | Recommended | Optional |
| Rollback/recovery plan | Required | Required where relevant | Optional | Not required |
| Incident/problem report process | Required | Required | Recommended | Optional |

---

## 6. Requirement Rules

### 6.1 Requirement Format

Requirements must use stable identifiers.

Recommended format:

```text
REQ-<MODULE>-<NUMBER>
DERIVED-<MODULE>-<NUMBER>
SEC-<MODULE>-<NUMBER>
DATA-<MODULE>-<NUMBER>
OPS-<MODULE>-<NUMBER>
```

Examples:

```text
REQ-CHECKOUT-001
SEC-AUTH-003
DATA-LAZARUS-002
DERIVED-GRANT-004
OPS-REDIS-001
```

### 6.2 Requirement Quality

Requirements must be:

- Specific.
- Testable.
- Unambiguous.
- Owned by a module or feature.
- Traceable to code and tests where applicable.
- Updated when behavior changes.

Bad requirement:

```text
The checkout should work properly.
```

Acceptable requirement:

```text
REQ-CHECKOUT-003
The system shall decrement sellable stock exactly once for each successfully paid order.
```

### 6.3 Derived Requirement Rule

Any behavior discovered during implementation that affects correctness, security, recovery, data integrity, or operational behavior must be documented as a derived requirement.

Derived requirements must not remain hidden inside code comments, utility classes, or developer memory.

Example:

```text
DERIVED-WEBHOOK-002
The payment webhook handler shall be idempotent and safe to process more than once for the same provider event ID.
```

---

## 7. Traceability

ID-AL1 and ID-AL2 components must maintain traceability from requirements to implementation and verification.

A minimal traceability matrix must include:

| Requirement | Code | Tests | Evidence | Status |
|---|---|---|---|---|
| REQ-CHECKOUT-001 | `CheckoutService.validateStock()` | `CheckoutServiceTest.rejectsOutOfStock()` | Unit test report | Verified |
| REQ-CHECKOUT-002 | `OrderService.createOrder()` | `CheckoutTransactionIT.rollbackPreservesStock()` | Integration test | Verified |

Traceability may be maintained in Markdown, issue tracker records, code review descriptions, or dedicated tooling. The tool does not matter as much as the evidence being current and reviewable.

Traceability must be updated when:

- Requirements change.
- Critical code moves.
- Tests are renamed or removed.
- Behavior changes.
- A defect exposes missing coverage.

---

## 8. Architecture Rules

### 8.1 Separate Critical Logic from Runtime Glue

Critical business, security, permission, financial, and storage logic must not be buried directly inside controllers, Bukkit listeners, GUI event handlers, scheduled jobs, or raw transport handlers.

Bad structure:

```text
Controller / Listener
  -> validates input
  -> applies business rules
  -> mutates database
  -> publishes event
  -> handles error policy
```

Required structure for ID-AL1 and ID-AL2:

```text
Controller / Listener / UI Handler
  -> Application Service
      -> Domain Service / Policy
          -> Repository / Gateway
          -> Event Publisher
          -> Audit Writer
```

Critical logic must be testable without requiring the full production runtime whenever practical.

### 8.2 Explicit Transaction Boundaries

State-changing operations must define their transaction boundary.

For Java/Spring systems:

- ID-AL1 database mutations must occur inside explicit service-layer transactions.
- Controllers must not directly coordinate multi-repository critical mutations.
- Payment, stock, refund, and order state transitions must be atomic or have explicit compensation behavior.

### 8.3 Explicit Failure Behavior

Critical systems must define what happens when dependencies fail.

Examples:

- Database unavailable.
- Redis unavailable.
- Payment provider retries webhook.
- User disconnects during reward delivery.
- Profile load fails during permission check.
- Local encrypted database cannot be opened.
- TPM unseal operation fails.
- Migration partially applies.

Failure behavior must not be accidental.

### 8.4 Fail Closed for Security

Authentication, authorization, permission, and secret-handling systems must fail closed by default.

Examples:

- Missing profile must not grant admin permissions.
- Redis outage must not grant elevated access.
- Invalid token must not become anonymous privileged access.
- Failed TPM unseal must not fall back to plaintext key storage.
- Failed role lookup must not assume highest role.

---

## 9. Implementation Standards

## 9.1 Java / Spring Boot

For ID-AL1 and ID-AL2 Java/Spring code:

- Business-critical logic must live in service/domain layers, not controllers.
- Use explicit `@Transactional` boundaries for multi-step state changes.
- Avoid silent catch blocks.
- Do not trust client-provided role, price, stock, permission, or identity fields.
- Enforce authorization server-side.
- Do not rely on UI visibility as a security boundary.
- Validate all externally supplied identifiers.
- Use immutable request/response models where practical.
- Avoid mutable static state for authoritative data.
- Record audit entries for critical admin or financial actions.
- Snapshot mutable business values at transaction time where historical correctness matters.
- Payment and webhook handlers must be idempotent.
- Database migrations must be reviewed for rollback and data impact.

Forbidden or restricted in ID-AL1:

- Direct repository mutation from controllers.
- Unbounded async task creation.
- Swallowing exceptions without audit/logging.
- Security decisions based only on frontend fields.
- Critical state mutation without transaction or compensation strategy.
- Ad-hoc role string comparisons spread across the codebase.

## 9.2 C++17

For ID-AL1 and ID-AL2 C++17 code:

- Use RAII for all resource ownership.
- Prefer rule-of-zero designs.
- Use rule-of-five explicitly when owning resources directly.
- Prefer `std::unique_ptr` by default.
- Use `std::shared_ptr` only when shared ownership is real and documented.
- Avoid naked owning pointers.
- Avoid unchecked buffer operations.
- Avoid undefined behavior.
- Avoid manual lifetime coupling without clear ownership documentation.
- Avoid global mutable state for sensitive or authoritative data.
- Avoid custom cryptographic protocols.
- Avoid unnecessary copies of secret material.
- Zeroize sensitive buffers where practical.
- Build sanitizer-clean before release where tooling allows.
- Treat compiler warnings in project code as release blockers for critical modules.

Required review areas for C++ critical code:

- Object lifetime.
- Ownership transfer.
- Exception safety.
- Integer bounds.
- File/database handle lifetime.
- Secret material lifetime.
- Thread synchronization.
- Error propagation.
- Partial write/corruption behavior.

## 9.3 Minecraft / Bukkit / Paper / Proxy Systems

For ID-AL1 and ID-AL2 Minecraft infrastructure:

- Do not perform blocking database or Redis calls on the main server thread.
- Do not access unsafe Bukkit API from async threads.
- Keep domain logic outside listeners and commands where practical.
- Permission failure must not grant elevated access.
- Distributed update messages must be idempotent where practical.
- State updates must reject stale versions where ordering matters.
- Redis packet replay must be safe.
- Cache invalidation must be explicit.
- Profile load failures must have defined behavior.
- Rank inheritance cycles must be rejected.
- Grant expiry must use trusted server-side time.
- Player disconnect during reward delivery must not duplicate or lose authoritative rewards silently.
- Economy mutations must have audit or transaction-like behavior where feasible.

High-risk Minecraft systems include:

- Permissions.
- Grants.
- Ranks.
- Punishments.
- Staff/admin tools.
- Economy.
- Crates.
- Paid rewards.
- Player data persistence.
- Redis-backed cache synchronization.

## 9.4 Retail / POS / E-Commerce Systems

For retail and e-commerce systems:

- Product price at order time must be snapshotted.
- Stock mutation must be transactional or explicitly compensating.
- Payment webhooks must be idempotent.
- Refunds must be idempotent and auditable.
- Admin actions must be auditable.
- Customer and employee data access must be authorized server-side.
- Failed payment must not commit fulfillment state.
- Duplicate provider events must not duplicate orders, refunds, rewards, or stock movement.
- Order state transitions must be explicit.
- Inventory adjustments must record actor, reason, timestamp, and before/after state where practical.

---

## 10. Verification Standards

### 10.1 Requirements-Based Testing

ID-AL1 and ID-AL2 requirements must have corresponding tests or a documented reason why automated testing is not practical.

Test names should clearly describe behavior.

Recommended test comment format:

```java
@Test
void rejectsCheckoutWhenRequestedQuantityExceedsAvailableStock() {
    // traces: REQ-CHECKOUT-001
}
```

### 10.2 Robustness Testing

Critical code must be tested against abnormal, malformed, duplicate, stale, and boundary inputs.

Retail examples:

- Negative quantity.
- Zero quantity.
- Duplicate webhook.
- Expired token.
- Payment success followed by stock failure.
- Stock changed between cart and checkout.
- Refund attempted twice.
- Missing tax category.
- Invalid barcode.
- Database rollback.

Minecraft examples:

- Redis message delivered twice.
- Redis message delivered out of order.
- Grant expires while player joins.
- Player disconnects during reward delivery.
- Rank deleted while grant references it.
- Permission profile fails to load.
- Inheritance cycle exists.
- Cache update races command authorization.

Lazarus examples:

- Database file missing.
- Database file corrupted.
- Wrong workstation TPM state.
- Export interrupted.
- Import file malformed.
- Recovery key mismatch.
- SQLCipher open failure.
- Unexpected shutdown during write.

### 10.3 Coverage

Coverage is evidence, not proof of correctness.

Coverage gates should target critical modules, not entire applications indiscriminately.

Recommended minimums:

| Assurance Level | Coverage Expectation |
|---|---|
| ID-AL1 | High branch coverage on critical service/domain logic |
| ID-AL2 | Meaningful branch and line coverage on important paths |
| ID-AL3 | Coverage for complex logic |
| ID-AL4 | Optional |

Bad policy:

```text
The entire project must have 90% coverage.
```

Better policy:

```text
checkout-core must maintain 90% branch coverage.
auth-token must maintain 90% branch coverage.
grant-resolution must maintain 95% branch coverage.
view templates are excluded from coverage gates.
```

### 10.4 Manual Review

Manual review is required for ID-AL1 and ID-AL2 changes.

Review must address:

- Requirement correctness.
- Transaction behavior.
- Security implications.
- Failure behavior.
- Race conditions.
- Data integrity.
- Rollback/recovery.
- Logging/audit impact.
- Compatibility and migration impact.

Reviewers must not approve critical changes by only checking style or syntax.

---

## 11. Configuration Management

Critical software releases must be reproducible enough to identify what was shipped.

For ID-AL1 and ID-AL2 releases, record:

- Git commit.
- Version number.
- Build timestamp.
- Build environment.
- Compiler/JDK/runtime version.
- Dependency versions.
- Database migration version.
- Configuration version.
- Artifact hash.
- Test summary.
- Known issues.
- Rollback instructions where applicable.

Configuration files that affect security, payment, inventory, storage, or permissions must be versioned or backed up before production changes.

Secrets must not be committed to source control.

---

## 12. Release Evidence

Every ID-AL1 and ID-AL2 release must produce a release evidence bundle.

Recommended structure:

```text
release/<date>-<project>-<version>/
  release-notes.md
  changed-requirements.md
  traceability.md
  test-summary.md
  security-review.md
  migration-summary.md
  rollback-plan.md
  build-info.txt
  artifact-sha256.txt
```

Minimum `build-info.txt` fields:

```text
Project:
Version:
Git commit:
Build timestamp:
Runtime version:
Dependency lock/hash:
Database migration version:
Configuration version:
Artifact SHA-256:
Release owner:
```

A release must not be considered production-ready until critical evidence is complete or explicitly waived.

Waivers must document:

- What requirement or evidence is waived.
- Why the waiver exists.
- Risk accepted.
- Expiration or follow-up action.

---

## 13. Incident and Problem Report Handling

Production defects in ID-AL1 or ID-AL2 systems must create a problem report.

Problem report format:

```text
PR-YYYY-NNNN
Title:
Severity:
Detected in:
Affected system:
Affected requirements:
Root cause:
Impact:
Fix:
Regression tests:
Release containing fix:
Follow-up actions:
```

Example:

```text
PR-2026-0007
Title: Duplicate payment webhook decremented stock twice
Severity: ID-AL1
Detected in: production
Affected system: Pedigree checkout
Affected requirements: REQ-WEBHOOK-001, REQ-STOCK-003
Root cause: webhook handler did not enforce provider event idempotency
Impact: incorrect stock quantity after duplicate provider retry
Fix: added unique provider event table and idempotent processing guard
Regression tests: PaymentWebhookIT.duplicateWebhookDoesNotDuplicateStockMutation()
Release containing fix: v1.4.3
Follow-up actions: audit all webhook handlers for idempotency
```

A defect is not fully closed until:

- The root cause is understood.
- The affected requirement is updated or confirmed.
- A regression test exists where practical.
- The fix is released or explicitly deferred.

---

## 14. Security Assurance

Security-sensitive components must document:

- Assets being protected.
- Threat actors.
- Trust boundaries.
- Authentication model.
- Authorization model.
- Secret storage model.
- Audit requirements.
- Failure behavior.
- Recovery behavior.

### 14.1 Authentication and Authorization

- Authorization must be enforced server-side.
- Tokens must have defined expiration behavior.
- Token validation failure must fail closed.
- Role/permission checks must be centralized where practical.
- Admin actions must be audited.
- Privilege escalation paths must be reviewed.

### 14.2 Secret Handling

- Secrets must not be committed to source control.
- Secrets must not appear in logs.
- Secrets must not be exposed through diagnostics endpoints.
- Local secrets must be protected using OS-appropriate storage mechanisms.
- Sensitive local tools should document key lifecycle and recovery assumptions.

### 14.3 Local Encrypted Storage

For systems such as Lazarus:

- SQLCipher configuration must be documented.
- TPM sealing assumptions must be documented.
- Recovery/export flow must be tested.
- Exported data must be encrypted to the target workstation or authorized recovery key.
- Unsealed plaintext data must not be persisted outside the encrypted database/export flow.
- Logs must not contain sensitive call-list data.
- Database corruption behavior must be tested.
- Backup and restore behavior must be documented.

---

## 15. Operational Assurance

Critical systems must include operational documentation sufficient to recover from common failures.

Required for ID-AL1 and ID-AL2:

- Deployment steps.
- Configuration requirements.
- Required runtime dependencies.
- Backup process.
- Restore process.
- Rollback process.
- Log locations.
- Health checks.
- Known failure modes.
- Manual recovery steps.

Enterprise Windows deployments must not assume administrator privileges at runtime unless explicitly justified.

Runtime dependencies must be documented, including:

- Java runtime version.
- Native libraries.
- VC++ redistributables.
- SQLCipher/OpenSSL dependencies.
- Database drivers.
- Local filesystem permissions.
- Service account permissions.

---

## 16. Project-Specific Assurance Profiles

## 16.1 Pedigree

Likely ID-AL1 areas:

- Checkout.
- Payment webhook handling.
- Refunds.
- Stock decrement.
- Admin authorization.
- Customer account security.

Likely ID-AL2 areas:

- Product management.
- Inventory adjustments.
- Loyalty system.
- Order status transitions.
- Admin reporting.

Core requirements:

```text
REQ-CHECKOUT-001
The system shall reject checkout when requested item quantity exceeds available sellable stock.

REQ-CHECKOUT-002
The system shall perform final stock validation inside the same transactional boundary as order creation or stock reservation.

REQ-WEBHOOK-001
The system shall process each payment provider event idempotently.

REQ-ORDER-001
The system shall allow order state changes only through approved state transitions.

REQ-AUDIT-001
The system shall record an audit entry for critical admin actions.
```

## 16.2 Lazarus

Lazarus is ID-AL1 if it stores sensitive call-list data.

Required evidence:

- Threat model.
- Key lifecycle document.
- TPM sealing assumptions.
- SQLCipher configuration record.
- Export/import design.
- Backup/recovery test.
- Corruption handling test.
- Sanitizer-clean build for release candidates where practical.
- Manual security review before production use.

Core requirements:

```text
REQ-LAZARUS-001
The system shall store call-list records only inside an encrypted SQLCipher database.

REQ-LAZARUS-002
The system shall not store the database encryption key in plaintext on disk.

REQ-LAZARUS-003
The system shall seal or protect local key material using workstation-bound protection where supported.

REQ-LAZARUS-004
The system shall support authorized export encrypted for an approved replacement workstation or recovery key.

REQ-LAZARUS-005
The system shall not require administrator privileges during normal runtime operation.
```

## 16.3 Hephaestus / Permission Infrastructure

Hephaestus-style permissions, grants, ranks, and punishments are ID-AL2, or ID-AL1 when protecting staff/admin commands.

Core requirements:

```text
REQ-GRANT-001
The system shall select the highest-priority non-expired grant as the player's active rank.

REQ-GRANT-002
The system shall expire grants based on trusted server-side time.

REQ-GRANT-003
The system shall propagate grant changes to active server nodes within the configured synchronization window.

REQ-GRANT-004
Grant update messages shall be idempotent and safe to replay.

REQ-GRANT-005
A stale grant update shall not overwrite a newer grant state.

REQ-PERM-001
Failure to load a permission profile shall not grant elevated permissions.
```

## 16.4 Minecraft Economy / Crates / Rewards

Economy, crates, and paid rewards are ID-AL2.

Core requirements:

```text
REQ-REWARD-001
The system shall not deliver duplicate rewards when the same reward event is processed more than once.

REQ-REWARD-002
The system shall define behavior when a player's inventory is full during reward delivery.

REQ-REWARD-003
The system shall record failed reward delivery attempts for administrative recovery.

REQ-ECON-001
The system shall not withdraw currency without either delivering the purchased item/reward or recording a compensating failure state.
```

## 16.5 Apollo / Cathedral

Apollo and Cathedral are usually ID-AL2 or ID-AL3, depending on the data being handled.

Core requirements:

```text
REQ-CODEBOOK-001
The system shall preserve historical codebook entries until explicitly retired by an authorized user.

REQ-CODEBOOK-002
The system shall record the actor and timestamp for administrative modifications where practical.

REQ-EXPORT-001
The system shall generate exports using validated source data only.
```

---

## 17. CI/CD Expectations

For ID-AL1 and ID-AL2 modules, CI should perform:

```text
1. Compile/build.
2. Formatting check.
3. Static analysis where practical.
4. Unit tests.
5. Integration tests where applicable.
6. Coverage gate for critical modules.
7. Dependency vulnerability scan where practical.
8. Build artifact.
9. Generate artifact hash.
10. Attach or update release evidence.
```

Java recommended tools:

- Gradle test tasks.
- JaCoCo for coverage.
- Testcontainers for database-backed integration tests.
- Static analysis such as SpotBugs, Error Prone, or equivalent.
- Dependency vulnerability scanning.

C++ recommended tools:

- Compiler warnings enabled.
- Sanitizer builds for debug/release candidates.
- Static analysis where practical.
- Fuzz tests for parsers/importers/exporters where practical.
- Reproducible artifact hashing.

Minecraft recommended approach:

- Unit-test domain modules separately from Bukkit/Paper runtime.
- Contract-test Protobuf schemas.
- Test Redis consumers without a live Minecraft server where practical.
- Keep listener logic thin.

---

## 18. Change Control

Changes to ID-AL1 and ID-AL2 components must answer:

- What requirement changed?
- What code changed?
- What tests prove the behavior?
- What failure mode was considered?
- What rollback/recovery path exists?
- What data migration risk exists?
- What security impact exists?

Emergency fixes may bypass normal process only when production impact requires immediate action.

Emergency bypasses must be followed by:

- Problem report.
- Post-fix review.
- Regression test.
- Traceability update.
- Release evidence update.

---

## 19. Minimum Documentation Set

For each ID-AL1 project:

```text
docs/assurance/
  assurance-profile.md
  requirements.md
  derived-requirements.md
  threat-model.md
  traceability.md
  verification-plan.md
  release-checklist.md
  operational-recovery.md
```

For each ID-AL2 project:

```text
docs/assurance/
  assurance-profile.md
  requirements.md
  traceability.md
  verification-notes.md
  release-checklist.md
```

For ID-AL3 projects, lightweight documentation is acceptable.

For ID-AL4 projects, documentation is optional unless required by project policy.

---

## 20. Release Checklist

Before releasing an ID-AL1 or ID-AL2 component:

```text
[ ] Assurance level assigned.
[ ] Requirements updated.
[ ] Derived requirements captured.
[ ] Traceability updated.
[ ] Unit tests passed.
[ ] Integration tests passed where applicable.
[ ] Critical coverage reviewed.
[ ] Static analysis reviewed where applicable.
[ ] Security impact reviewed.
[ ] Migration impact reviewed.
[ ] Rollback/recovery path documented.
[ ] Build artifact produced.
[ ] Artifact hash recorded.
[ ] Release notes written.
[ ] Known issues documented.
```

---

## 21. Waivers

A waiver is allowed only when strict compliance is impractical or disproportionate.

Waiver format:

```text
WAIVER-YYYY-NNNN
Requirement / Evidence Waived:
Reason:
Risk Accepted:
Temporary or Permanent:
Expiration / Follow-up:
Approved By:
```

Waivers must not be used to normalize sloppy engineering. Repeated waivers for the same area indicate the standard or architecture needs correction.

---

## 22. Enforcement Philosophy

This standard is not intended to create paperwork for its own sake.

The standard exists to force engineering clarity around the systems where failure matters.

Acceptable shortcuts:

- Lightweight Markdown instead of enterprise tooling.
- Manual traceability for small projects.
- Risk-based testing instead of blanket coverage goals.
- Minimal documentation for low-impact code.

Unacceptable shortcuts:

- Critical behavior with no requirement.
- Critical state mutation with no tests.
- Security behavior hidden only in UI logic.
- Payment or stock mutation without idempotency review.
- Permission failure that grants elevated access.
- Encrypted storage with undocumented key lifecycle.
- Production release with unknown build provenance.
- Repeated incident class with no regression test.

---

## 23. Core Principle

Insidious Development does not treat critical software as "probably fine."

For critical systems, correctness must be demonstrated through requirements, implementation discipline, verification, controlled release evidence, and incident learning.

The standard is simple:

> If failure matters, prove the behavior. If you cannot prove it, reduce the risk, document the assumption, or do not ship it as critical software.

