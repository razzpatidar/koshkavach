# Manual assurance review

Reviewer / date / reference / modules / source commit:

- [ ] Requirements are measurable and reflected in the design.
- [ ] Derived requirements and affected trace rows identified.
- [ ] No authorization default-open path; source of truth is authoritative.
- [ ] Transaction, idempotency, retries and concurrent access reviewed.
- [ ] Dependency outages, partial writes, compensation and crash recovery reviewed.
- [ ] Untrusted input, bounds/overflow, replay and stale state tested.
- [ ] Sensitive data, keys, logs, audit trails and access boundaries reviewed.
- [ ] Java/C++/Bukkit-specific runtime and thread constraints checked as applicable.
- [ ] Migration, compatibility, rollback/backups and restoration reviewed.
- [ ] Automated run evidence verified, not fabricated; gaps stated.
- [ ] Project-specific coverage gate and excluded logic assessed.
- [ ] No unreviewed AD/ID-AL1 critical fault remains.

Findings (severity, file:line, affected requirement, impact, suggested correction):

Disposition / approval or rejection / follow-ups:
