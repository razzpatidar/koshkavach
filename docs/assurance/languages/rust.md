# Rust assurance profile

Apply with ID-SAS-001, not as a replacement. For critical code, trace applicable failure modes to requirements, tests and actual evidence. Respect project conventions and document exceptions.

- Respect Cargo workspace, edition, MSRV, target and feature matrix; verify supported feature combinations rather than assuming all-features is valid.
- Prefer Result/Option, typed domain errors, ownership, borrowing and RAII; no unwrap, expect, panic!, todo!, unimplemented! or unchecked indexing in ID-AL1/2 production paths without documented invariant/waiver and targeted tests. Test code may use assertions and expect for diagnostics.
- Minimize unsafe; document SAFETY invariants, aliasing/lifetime/alignment, initialization, FFI ownership and unwind boundaries. Do not add unsafe merely to bypass the borrow checker; review unsafe dependency exposure.
- Review integer overflow behavior in debug/release, fallible conversions, allocation bounds, poisoning, cancellation safety, Send/Sync and async blocking/locks across await. Bound queues/tasks and ensure shutdown joins/drains owned work.
- Use cargo fmt --check, Clippy with warnings denied for supported targets/features, cargo test --locked, advisory scanning (cargo audit or deny), coverage and fault/property/fuzz tests where appropriate. Miri and sanitizers are supplementary and target/toolchain dependent.
- Verify release profile and panic strategy, build.rs, proc macros, feature resolution and native dependencies; no unchecked failure or panic as routine error handling.
