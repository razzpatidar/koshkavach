---
name: assurance-minecraft-platform
description: Review plugin/proxy behavior under Paper/Bukkit/Folia/Velocity and supported client/server versions. Trigger for plugin listeners, commands, schedulers, profiles, inventories, ranks, economy, packets or proxy routing.
---

# assurance-minecraft-platform

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Record supported server versions (including legacy 1.8 if applicable), Java target, API dependency versions and which scheduler/thread model is active; never assume latest APIs exist.
2. Check main-thread versus async calls and Folia region/entity/global scheduler ownership. Avoid blocking DB/Redis on the server tick and unsafe cross-region access.
3. Verify player-join/disconnect/reconnect sequences, duplicate events, shutdown, stale cache, world transfer, proxy forwarding identity and message replay.
4. Treat ranks, permissions, staff controls, currency and rewards as authoritative state; require fail-closed permission lookup, version ordering, idempotent mutations and audit/recovery evidence.
5. Unit-test domain code independently; use mock servers or integration fixtures for event wiring and a version compatibility matrix. Test common and oldest supported versions explicitly.
6. Record measured TPS/latency impact for hot paths where relevant, map results to requirements and document unsupported runtime combinations before release.
