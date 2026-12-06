# ADR 0018: Fixed-Point Substrate for Tunnel Physics

- Status: Accepted
- Date: 2026-11-17
- Deciders: Game systems architecture

## Context

The tunnel mode needs reproducible state transitions. The 2D audit inventory records 20
non-basic math invocations across ten state/physics units: five `sin`, five `cos`, one `atan2`,
eight `hypot`, and one `StrictMath.pow`. ARM64 CI run 44112987043 was manually dispatched on
commit `041acd7f8bd40f4e2b312b4b1857b682df3099dc`. Its committed artifact manifest reports
`hashVectors=pass` and `traceParity=fail`. Eleven 2D traces matched; `spin-decay` diverged at step
1238. See the [audit report](../../docs/determinism/2d-audit.md) and
[ARM64 job](https://github.com/RamilKhamatyarov/remimho/actions/runs/44112987043/job/134143336027).

A later dispatch, [run 46683911388](https://github.com/RamilKhamatyarov/remimho/actions/runs/46683911388)
(2026-12-01, commit `15702e68`), matched all twelve 2D traces and passed the blocking checks on the
same 2D sources and references. The two runs disagree, so the floating-point 2D path has no
demonstrated cross-architecture guarantee.

## Decision

Use fixed-point Q32.32 for tunnel physics. The 2026-11-17 divergence demonstrates that the current
floating-point path is not bit-identical across the tested x86-64 and ARM64 environments;
fixed-point is the lower-risk choice for new deterministic physics. A single agreeing run
(2026-12-01) does not overturn that observation and does not by itself prove stability.
`hashVectors=pass` proves only the integer-defined state hasher is portable; it does not attest
Q32.32 operation vectors. ARM64 parity of the tunnel reducer is established separately by run
46683911388, where the blocking step including the committed golden traces passed.

`TunnelScalar` stores a signed raw `Long` scaled by 2^32. Its representable range is
`[-2^31, 2^31 - 2^-32]` world units, with resolution 2^-32 (approximately 2.3283e-10). The tape
limits dimensions to 10,000 units, comfortably within that range. `TunnelMath` uses integer
arithmetic, `BigInteger` intermediates for multiply/divide, truncation toward zero, and exact
conversion back to `Long`; unrepresentable results fail rather than wrap. No trigonometric or
platform math operation is provided by this initial facade. Physics requiring such operations must
extend it with specified integer algorithms and committed operation vectors before use.

## Scope and Evidence

The scalar, arithmetic facade, reducer and committed tunnel physics goldens are isolated under
`ru.rkhamatyarov.tunnel`. Run 44112987043 uploaded `determinism-arm64`; the manifest identifies
`aarch64`, runner `github-44112987043-2-arm64`, hash vectors passing, and 2D trace parity failing.
The artifact reports OpenJDK 64-Bit Server VM 21.0.13.1+2-LTS. It does not report the physical CPU
model or OS release. Run 46683911388 uploaded the same artifact name with the blocking parity step
and the 2D trace step passing; its JVM and CPU strings were not read from the artifact. Tunnel
operation-vector parity is not equivalent to running the tunnel reducer and comparing its physics
traces on ARM64; run 46683911388 ran both.

## Consequences

- Tunnel scalar range and truncation semantics are explicit and tested.
- Q32.32 uses `BigInteger` intermediates and costs more than primitive floating-point arithmetic;
  the explicit range, truncation and overflow behavior improves portability.
- Tunnel collision and curve behavior are implemented and pinned by committed goldens. The machine
  gate reports local implementation evidence separately from the ARM64 rows, which now pass but
  rest on one dispatched run.
- Live rooms, WebSockets, protobuf live state, frontend behavior, and 2D physics are unchanged.

## 2D Migration and Replay Compatibility

Migrating the existing 2D simulation would require changing state and arithmetic in ten inventory
units (`MviGameModels`, `MviReducer`, `TickReducer`, `PuckPhysics`, `BoundaryPhysics`,
`PaddlePhysics`, `LineCollisionPhysics`, `RabbitPhysics`, `SpeedModel`, and `OneTimerMechanic`),
including 20 non-basic math invocations and ordinary arithmetic throughout those units. This ADR
does not authorize that migration.

If a later 2D migration is approved, it requires replay version 4 with explicit numeric semantics.
Replay versions 1-3 must continue using their existing arithmetic and fixtures without behavioral
changes.

## Revisit Criteria

Revisit only if real ARM64 tunnel reducer traces diverge from the committed goldens or the fixed-point
range/precision proves inadequate. Do not infer tunnel parity from hash vectors or the 2D audit.
This decision does not authorize changing replay versions 1-3 or adding placeholder physics goldens.
## Follow-up

[ADR 0019](0019-tunnel-physics-mechanics.md), accepted 2026-11-19, implements tunnel physics using
the Q32.32 substrate selected here. The earlier claim that the ARM64 2D traces all matched was an
artifact interpretation error: run 44112987043 reports `traceParity=fail`. Run 46683911388 reports
the opposite on unchanged sources, so neither result alone describes the whole corpus; both are in
the audit report. A future 2D arithmetic migration remains out of scope and would require replay
version 4; versions 1-3 keep their current arithmetic.
