# CODEX harness setup

The `README.md` explains general project integration and how the assurance CLI works. No real project profile, requirements, tests or reviews are included by design.

1. Merge the contents of this directory into your actual repository root without clobbering existing instructions.
2. Configure `assurance/config.json` and run `python3 tools/assurance.py doctor`.
3. Review the standard and import real project requirements/trace links.
4. Before calling a critical component releasable, configure build and validation commands and protected Jenkins/Gitea CI.
5. Start your coding agent in the Git repository root and verify it loaded the repository instructions and project skills.
6. Codex: trust the repo's `.codex` project configuration; review `.codex/hooks.json` before trusting and verify on your installed version. Skills use `$assurance-plan` etc.
7. Role configs under `.codex/agents` are AI reviewers, not authorizing humans.

For Java, Kotlin, C/C++, Rust and Go starter configs, toolchain guidance and language-specific review profiles, see `docs/assurance/LANGUAGE-SETUP.md`. Merge examples into existing configs; do not overwrite real assurance state.
