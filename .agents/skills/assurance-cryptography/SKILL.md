---
name: assurance-cryptography
description: Review use of established crypto primitives, encryption-at-rest and secret lifecycle. Trigger for SQLCipher, TPM, key storage, signing, token generation, secure exports or sensitive logging.
---

# assurance-cryptography

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Identify secret types, threat model, key owners, device-binding assumptions, recovery/rotation plan and cleartext exposure boundaries.
2. Reject custom crypto protocols. Verify vetted library usage, supported cipher modes, authenticated encryption, nonce/IV uniqueness, entropy source, key derivation parameters and constant-time verification where applicable.
3. Inspect C++17 resource/secret lifetime, RAII, sensitive-buffer copies, zeroization assumptions and failure cleanup. Check TPM sealing/unsealing under wrong workstation state and absence of plaintext fallback.
4. Validate SQLCipher configuration, database file handling, encrypted backup/export, authorized recovery, corruption and lost-key behavior in a disposable environment.
5. Confirm logs, crash dumps, diagnostics, temporary files and CI artifacts do not reveal sensitive material. Never ask the agent to print secrets for debugging.
6. Record findings in security review/key-lifecycle docs and add tests for failures. Escalate to independent human specialist review for ID-AL1.
