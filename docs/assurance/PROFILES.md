# Domain review prompts (ID-SAS-001 §9 / §16)

Use when relevant; classify actual modules rather than copying example severity blindly.

## Java / Spring Boot / Kotlin

Service/domain boundaries, server-side authorization, validated IDs, `@Transactional`, DB constraints, duplicate writes, optimistic/pessimistic locking, backpressure and bounded executor, persistence snapshots, migration ordering and recovery, structured audit without secrets. For Kotlin, apply the same Java/Spring assurance obligations. Don't infer transactional safety from annotation placement alone (e.g. self-invocation).

## C++17 / encryption (Lazarus)

RAII, rule of zero/five, unambiguous ownership, safe integer arithmetic, no UB, overflow and short reads/writes, lock ordering, exception guarantees, sanitizer tests, fuzz importer/parser, TPM/SQLCipher key lifecycle, encrypted export/import and anti-leak guarantees, non-admin runtime.

## Minecraft (Bukkit/Paper/Folia/proxies)

Separate listeners/commands from domain rules. Keep blocking I/O off main/region threads; keep non-thread-safe API on correct executor. Across servers: monotonic versions, idempotent messages and durable authoritative state, replay/out-of-order test, expiry by trusted clock, safe no-profile permissions, no rewards lost/duplicated across disconnect and full inventories. For Folia, use appropriate region scheduling, never assume a single global main thread.

## Retail, inventory, checkout, POS

Server-priced orders, stock reservations and atomicity, exactly-once effect with idempotent provider event IDs, explicit state machine, payment/fulfillment separation, refund audit and race testing, inventory actor/reason/time/before-after, proper employee/customer authorization, recoverable reconciliation.

## Language-specific profiles

Read all applicable profiles in addition to the domain prompts above. For mixed-language repositories, explicitly review runtime, ABI, serialization and error/cancellation boundaries between languages.

| Language | Profile |
| --- | --- |
| Java | [Java/JVM](languages/java.md) |
| Kotlin | [Kotlin](languages/kotlin.md) |
| C/C++ | [Native C/C++](languages/cpp.md) |
| Rust | [Rust](languages/rust.md) |
| Go | [Go](languages/go.md) |

See [LANGUAGE-SETUP.md](LANGUAGE-SETUP.md) for build/test configuration and coverage limitations. Language choice does not change assurance classification or required evidence.
