---
paths:
  - "**/*.c"
  - "*.c"
  - "**/*.cc"
  - "*.cc"
  - "**/*.cpp"
  - "*.cpp"
  - "**/*.cxx"
  - "*.cxx"
  - "**/*.h"
  - "*.h"
  - "**/*.hh"
  - "*.hh"
  - "**/*.hpp"
  - "*.hpp"
  - "**/*.hxx"
  - "*.hxx"
  - "**/*.ipp"
  - "*.ipp"
  - "**/*.inl"
  - "*.inl"
  - "**/*.tpp"
  - "*.tpp"
  - "**/*.ixx"
  - "*.ixx"
  - "**/*.cppm"
  - "*.cppm"
  - "**/*.c++"
  - "*.c++"
  - "**/*.h++"
  - "*.h++"
  - "**/*.mpp"
  - "*.mpp"
  - "**/*.cu"
  - "*.cu"
  - "**/*.cuh"
  - "*.cuh"
---

# C / C++ native

Read `docs/assurance/languages/cpp.md` and apply the relevant obligations.

- Respect the configured C++ standard (C++17 by default only when the project has no other baseline), compiler, ABI, target OS and architecture. Prefer RAII, Rule of Zero, explicit ownership, value semantics, const correctness and hpp/cpp separation; use m_ member naming if project conventions require it.
- Avoid undefined behavior, dangling views/references, signed overflow, narrowing, out-of-bounds access, invalid shifts and unsafe C-string handling; check short reads/writes and integer conversions at boundaries.
- Prefer explicit error results in exceptionless projects; never assume std::expected exists before C++23. If exceptions are disabled, verify allocation/failure semantics and third-party boundaries. Never silently discard errors.
- Bound concurrency and resource usage; document lock ordering, lifetime of async callbacks and shutdown behavior; use atomics only with justified memory ordering.
- For crypto/storage, use vetted libraries, authenticated encryption, secure key lifecycle and no plaintext fallback; test TPM/SQLCipher or other platform-specific failure paths when applicable.
- Configure compiler warnings, clang-format, clang-tidy, CTest/test framework, ASan/UBSan and separate TSan where supported, coverage and fuzzing. Exercise actual release ABI/platform; sanitizer success is not proof of memory safety.
