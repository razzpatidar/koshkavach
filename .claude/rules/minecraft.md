---
paths:
  - "**/plugin.yml"
  - "**/paper-plugin.yml"
  - "**/*Listener.java"
  - "**/*Command.java"
  - "**/*Listener.kt"
  - "**/*Command.kt"
---

# minecraft

For Bukkit/Paper/Folia, keep I/O off tick/region threads and Bukkit API on safe scheduler/thread. Persist authoritative reward/grant state durably; guard duplicate, stale and replayed distributed events. Permission lookup failure must deny elevated access.
