---
name: assurance-api-contracts
description: Protect service and protocol compatibility. Trigger for REST endpoints, Java/Kotlin DTOs, Protobuf/Redis packets, proxy messages, webhooks or external integrations.
---

# assurance-api-contracts

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Inventory providers, consumers, schema versions, authentication, failure codes and backwards-compatibility promises. Identify authoritative versus display-only fields.
2. Compare old/new request and response shape, field requiredness, defaults, validation, names, enums, pagination, timeouts and error semantics. Verify idempotency on retried commands/webhooks.
3. For Protobuf inspect field-number reuse, unknown-field behavior, wire compatibility and version negotiation. For REST inspect HTTP method semantics, status codes, auth and rate-limiting policy.
4. Add consumer/provider contract tests and migration scenarios against supported old/new versions; test malformed, missing and conflicting fields.
5. Document breaking changes, rollout sequencing and feature flags/rollback. Update requirement traces and test evidence.
6. Block releases that silently break a supported consumer or weaken authorization semantics.
