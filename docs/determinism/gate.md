# Tunnel physics gate

Status: OPEN for tunnel physics implementation (2026-11-19). The real fixed-step reducer and its
committed goldens exist, and the ARM64 rerun of 2026-12-01 passed the blocking checks and the 2D
trace comparison. That single run is the only ARM64 evidence for the current corpus; the audit
records an earlier ARM64 run that diverged.

- [x] Canonical hashing, completeness and committed vector tests verified by
  [`StateHashTest`](../../src/test/kotlin/ru/rkhamatyarov/determinism/StateHashTest.kt)
  and `src/test/resources/determinism/vectors/mvi-states.txt`.
- [x] Trace format, field diff and CLI exit status verified by
  [`TraceDiffTest`](../../src/test/kotlin/ru/rkhamatyarov/determinism/TraceDiffTest.kt)
  and the commands in [`README.md`](README.md).
- [x] Fresh-process and interpreter audit evidence recorded in
  [`2d-audit.md`](2d-audit.md); local run outputs are not committed.
- [x] [ARM64 CI run 46683911388](https://github.com/RamilKhamatyarov/remimho/actions/runs/46683911388)
  completed via `workflow_dispatch` on commit `15702e68`: the blocking `determinismParity` step and
  the `determinismParity2d` step both passed, so all 12 2D traces matched the committed x86
  references. The earlier run 44112987043 reported `traceParity=fail` with `spin-decay` diverging
  at step 1238 on the same 2D sources and references.
- [x] [ADR 0018](../../openspec/adr/0018-tunnel-numerical-substrate.md) and D5 select Q32.32
  based on the observed 2026-11-17 2D divergence. Hash-vector success is not trace-parity evidence.
- [x] Q32.32 operation vectors pass in the local blocking checks.
- [x] The 2026-12-01 ARM64 run's blocking `determinismParity` step passed, which exercises the
  hash vectors, the Q32.32 operation vectors and the tunnel golden traces on `aarch64`.
- [x] Input tape validation, truncation and deterministic recording verified by
  [`TunnelTapeTest`](../../src/test/kotlin/ru/rkhamatyarov/tunnel/TunnelTapeTest.kt)
  and [`tunnel-tape.md`](tunnel-tape.md).
- [x] Golden harness, scenario scripts and mutation self-tests verified with a
  stand-in reducer by [`TunnelGoldenHarnessTest`](../../src/test/kotlin/ru/rkhamatyarov/tunnel/TunnelGoldenHarnessTest.kt).
- [x] `updateTunnelGoldens` updater implemented against the real fixed-step reducer; it generates
  candidates from the committed scenario scripts, compares by default, and only writes after the
  bootstrap or ARM64-provenance guard. The three goldens are committed under
  `src/test/resources/tunnel/golden/`.
- [x] Tunnel physics parity was run on ARM64 against the reducer and committed goldens
  ([run 46683911388, ARM64 job](https://github.com/RamilKhamatyarov/remimho/actions/runs/46683911388/job/142772476777));
  the blocking `tunnel golden traces` check passed. The local `determinismParity` result is
  x86-only, so this row rests on that one dispatch.

The machine-readable status table is [`physics-gate.yaml`](physics-gate.yaml); run
[`determinismGate`](golden-updater.md#physics-gate) to print the evidence table. With every row
blocking row passing and resolving, it prints `GATE OPEN` and exits zero. The ARM64 rows stay
non-blocking observations: one ARM64 environment matched the committed 2D traces, another
diverged, and the tunnel goldens have matched once.

Tunnel physics is defined in [ADR 0019](../../openspec/adr/0019-tunnel-physics-mechanics.md). The
gate covers the determinism foundation and the standalone physics; it does not authorize room,
WebSocket, protobuf state or frontend integration.
