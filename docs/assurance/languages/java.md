# Java / JVM assurance profile

Apply with ID-SAS-001, not as a replacement. For critical code, trace applicable failure modes to requirements, tests and actual evidence. Respect project conventions and document exceptions.

- Respect the actual JDK, bytecode target and API baseline (including Java 8 where required); no unsupported runtime APIs or newer language syntax.
- Prefer explicit interfaces, constructor injection, immutable value objects, guard clauses and clear domain/service boundaries; follow existing naming and package conventions. Avoid nested classes where the project convention prohibits them.
- Use Optional for appropriate absent return values, not as a substitute for validating nullable inputs; never call get() without a proven presence invariant.
- Bound executors, queues and timeouts; handle CompletableFuture exceptional completion, cancellation and interruption. Never block Minecraft tick/region threads.
- Review equals/hashCode, numeric overflow, resource closure, thread confinement, collection mutability and safe publication. Use try-with-resources and preserve exception context.
- In Spring, verify real transaction/proxy boundaries, isolation, rollback, optimistic locking, idempotency and authorization; annotation presence alone is not proof.
- Run tests on the deployed JDK or compatibility matrix; use configured Spotless/Checkstyle, SpotBugs, JUnit, JaCoCo branch enforcement and dependency scanning as applicable.
