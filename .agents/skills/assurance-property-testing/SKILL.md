---
name: assurance-property-testing
description: Explore invariants and malformed/boundary input beyond example-based tests. Trigger for parsers, serialization, money/quantity arithmetic, state machines, SQL import/export, reward selection or complex data transformations.
---

# assurance-property-testing

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Extract invariant properties from shall requirements, e.g. no negative stock, roundtrip serialization, monotonic version acceptance, idempotent replay, consistent permission resolution.
2. Define valid generators and malicious/invalid generators; include empty, max, overflow, Unicode, malformed encoding, duplicate messages and stale timestamps.
3. Use language-appropriate tools only when installed/configured (Hypothesis, jqwik, QuickTheories, libFuzzer, cargo-fuzz, etc.). Keep deterministic seeds, shrinking output and corpus files for reproducible failures.
4. Fuzz parsers, importers and deserializers in isolated processes under resource limits; no live DB or production external calls.
5. Convert minimized counterexamples into named regression tests referencing their requirements; attach sanitizer output as applicable.
6. Report coverage of properties, budgets, limitations and unexplored state space; do not mistake fuzz duration for proof.
