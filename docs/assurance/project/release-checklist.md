# Release checklist

Status: Draft — release BLOCKED.

- [ ] Assign human release/requirement owners and accept derived criteria.
- [ ] Human security specialist accepts SEC-AUTH-001 implementation, credential provisioning/rotation and TLS boundary.
- [ ] Review and commit all source, tests, harness and configuration inputs.
- [ ] Run configured verification at that exact commit in protected CI; inspect assertions and reports.
- [ ] Set a reviewed branch-coverage policy, interpret JaCoCo branches and close gaps.
- [ ] Configure/review dependency vulnerability analysis and dependency locks/provenance.
- [ ] Obtain human code/security/coverage/transaction/release attestations tied to the final fingerprint.
- [ ] Complete operational recovery/retention review and supported platform checks.
- [ ] Run assurance.py release with the exact refreshed build/distributions/koshkavach.zip; inspect its artifact binding.

No checked item is implied by an agent completing implementation. No deployment is authorized by this checklist.

AWS additions: review application/task-execution IAM separation, TLS/secret provisioning, SNS/SQS delivery duplication, retained resource cleanup, storage growth and canonical S3 recovery. Validate the target AWS account/region and image digest before deploying; LocalStack verification is not authorization to deploy.
