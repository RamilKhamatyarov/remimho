# Determinism tools

Run from the repository root with JDK 21. On Windows replace `./gradlew` with
`.\gradlew.bat`. These diagnostic tasks are not dependencies of `build`.

```sh
./gradlew traceRecord --args="src/test/resources/demo.replay build/determinism/demo.trace"
./gradlew traceDump --args="src/test/resources/demo.replay 1 build/determinism/demo.dump"
./gradlew traceDiff --args="build/determinism/demo.trace build/determinism/demo.trace"
./gradlew determinismAudit -PauditLabel=first
./gradlew determinismAudit -PauditLabel=second -PauditCompare=first
./gradlew determinismAudit -PauditLabel=interpreted -PauditCompare=first -PauditJvmArgs=-Xint
./gradlew determinismParity
./gradlew determinismParity2d
```

The CLI reports status 0 for agreement, 1 for divergence and 2 for invalid or
incomparable inputs. Gradle wraps a nonzero child status as a failed task.
Trace comparisons report shared-prefix agreement separately from length differences;
the audit requires identical lengths as well as identical hashes.

State hash vectors, Q32.32 operation vectors and tunnel golden traces block CI. The manually
dispatched [ARM64 run 46683911388](https://github.com/RamilKhamatyarov/remimho/actions/runs/46683911388)
passed all three and matched all 12 committed 2D traces. The earlier
[run 44112987043](https://github.com/RamilKhamatyarov/remimho/actions/runs/44112987043) reported
`traceParity=fail` on the same sources, with `spin-decay` diverging at step 1238. See
[`2d-audit.md`](2d-audit.md) for both runs and the per-recording table.

Reference regeneration is explicit: `./gradlew determinismUpdateReferences`.
Review any reference changes; do not regenerate them merely to hide a failure.
The tunnel input tape, Q32.32 vectors, state hash contract, real fixed-step reducer and committed
physics goldens are available under `ru.rkhamatyarov.tunnel`. Live integration is still absent.
The 2026-11-17 ARM64 divergence informed the Q32.32 tunnel decision in
[ADR 0018](../../openspec/adr/0018-tunnel-numerical-substrate.md); the 2026-12-01 ARM64 run
confirmed the tunnel goldens and substrate vectors there. See
[ADR 0019](../../openspec/adr/0019-tunnel-physics-mechanics.md), [`tunnel-tape.md`](tunnel-tape.md)
and [`gate.md`](gate.md).
