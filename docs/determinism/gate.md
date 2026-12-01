# Tunnel physics gate

Status: OPEN for tunnel physics implementation (2026-11-19). The real fixed-step reducer and its
committed goldens exist. This does not mean ARM64 tunnel physics parity has been established.

- [x] Canonical hashing, completeness and committed vector tests verified by
  [`StateHashTest`](../../src/test/kotlin/ru/rkhamatyarov/determinism/StateHashTest.kt)
  and `src/test/resources/determinism/vectors/mvi-states.txt`.
- [x] Trace format, field diff and CLI exit status verified by
  [`TraceDiffTest`](../../src/test/kotlin/ru/rkhamatyarov/determinism/TraceDiffTest.kt)
  and the commands in [`README.md`](README.md).
- [x] Fresh-process and interpreter audit evidence recorded in
  [`2d-audit.md`](2d-audit.md); local run outputs are not committed.
- [x] [ARM64 CI run 44112987043](https://github.com/RamilKhamatyarov/remimho/actions/runs/44112987043)
  completed via `workflow_dispatch`. Its manifest reports `hashVectors=pass` and
  `traceParity=fail`; 11/12 2D traces matched and `spin-decay` diverged at step 1238.
- [x] [ADR 0018](../../openspec/adr/0018-tunnel-numerical-substrate.md) and D5 select Q32.32
  based on the observed 2D divergence. Hash-vector success is not trace-parity evidence.
- [x] Q32.32 operation vectors pass in the local blocking checks.
- [ ] ARM64 Q32.32 operation-vector evidence is not reported by the supplied manifest and remains
  unverified there; `hashVectors=pass` applies only to the integer state hasher.
- [x] Input tape validation, truncation and deterministic recording verified by
  [`TunnelTapeTest`](../../src/test/kotlin/ru/rkhamatyarov/tunnel/TunnelTapeTest.kt)
  and [`tunnel-tape.md`](tunnel-tape.md).
- [x] Golden harness, scenario scripts and mutation self-tests verified with a
  stand-in reducer by [`TunnelGoldenHarnessTest`](../../src/test/kotlin/ru/rkhamatyarov/tunnel/TunnelGoldenHarnessTest.kt).
- [x] `updateTunnelGoldens` updater implemented against the real fixed-step reducer; it generates
  candidates from the committed scenario scripts, compares by default, and only writes after the
  bootstrap or ARM64-provenance guard. The three goldens are committed under
  `src/test/resources/tunnel/golden/`.
- [ ] ARM64 tunnel physics parity has not yet been run against the reducer and committed goldens.
  The local `determinismParity` result is x86-only.

The machine-readable status table is [`physics-gate.yaml`](physics-gate.yaml); run
[`determinismGate`](golden-updater.md#physics-gate) to print the evidence table. With every row
blocking row passing and resolving, it prints `GATE OPEN` and exits zero. Recorded 2D divergence
and pending ARM64 tunnel parity are explicitly non-blocking observations for this implementation
gate, not successful parity claims.

Tunnel physics is defined in [ADR 0019](../../openspec/adr/0019-tunnel-physics-mechanics.md). The
gate covers the determinism foundation and the standalone physics; it does not authorize room,
WebSocket, protobuf state or frontend integration.
