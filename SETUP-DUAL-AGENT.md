# Dual-agent harness: repository-root installation

This is the combined, repository-ready version of the two ID-SAS-001 harnesses.

Merge the archive **contents** into the root of your Git repository (not into a `claude/` or `codex/` subdirectory).

Expected agent-specific entries:

- `CLAUDE.md`, `.claude/` -- Claude Code instructions, rules, agents and skills.
- `AGENTS.md`, `.agents/skills/`, `.codex/` -- Codex instructions, skills, agent configs and optional hooks.

The shared `assurance/`, `tools/`, `docs/assurance/`, `tests/` and `ci/` are single copies used by both agents.

Check for name collisions with existing project files before merging. Do not blindly overwrite `CLAUDE.md`, `AGENTS.md`, `.gitignore`, `.claude/settings.json`, `.codex/config.toml` or assurance state/config files.

After merging:

1. Configure `assurance/config.json` for your actual project and assurance levels.
2. Run `python3 tools/assurance.py doctor` to identify configuration/evidence gaps.
3. Configure and run real verification commands in CI.
4. Open Claude Code/Codex from the repository root; confirm their instructions and skill definitions were loaded.

Initial readiness checks are supposed to fail until you provide real requirements, traceability, executed tests, evidence, and qualified human review. An AI reviewer does not replace human approval.

For Java, Kotlin, C/C++, Rust and Go starter configs, toolchain guidance and language-specific review profiles, see `docs/assurance/LANGUAGE-SETUP.md`. Merge examples into existing configs; do not overwrite real assurance state.
