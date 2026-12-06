---
paths:
  - "**/*.go"
  - "*.go"
  - "**/go.mod"
  - "go.mod"
  - "**/go.sum"
  - "go.sum"
  - "**/go.work"
  - "go.work"
  - "**/go.work.sum"
  - "go.work.sum"
---

# Go

Read `docs/assurance/languages/go.md` and apply the relevant obligations.

- Respect go.mod/go.work, toolchain, build tags, target GOOS/GOARCH and CGO/ABI constraints. Test shipped target configurations.
- Handle every meaningful error explicitly, preserve context with wrapping, and use errors.Is/As. No ignored errors, panic as routine control flow, recover that conceals defects, or log.Fatal in library code. Review nil interfaces and typed nil values.
- Propagate context.Context and deadlines, cancel owned contexts, close resources, bound goroutines/queues and document channel ownership. Verify cancellation, shutdown, races, leaks, deadlocks and WaitGroup lifecycle.
- Review slice/map aliasing, concurrent map access, integer conversion, untrusted allocation lengths, deferred cleanup errors, HTTP timeouts and body limits. Keep service boundaries testable and dependency injection simple.
- Minimize unsafe and CGO, with explicit ownership, lifetime and platform checks. Keep credentials and data out of logs.
- Use gofmt with a real nonzero-on-drift check, go vet, configured staticcheck, go test and go test -race on supported platforms, govulncheck and fuzz tests. Go built-in coverage is statement coverage, not branch coverage; never claim it proves the ID-AL1 branch threshold.
