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

Hash-vector checks block CI. In [ARM64 run 44112987043](https://github.com/RamilKhamatyarov/remimho/actions/runs/44112987043),
the manifest reports `hashVectors=pass` and `traceParity=fail`: 11/12 2D traces matched, with
`spin-decay` diverging at step 1238. Hash-vector success is not 2D trace parity. See
[`2d-audit.md`](2d-audit.md) for the per-recording table and runtime metadata.

Reference regeneration is explicit: `./gradlew determinismUpdateReferences`.
Review any reference changes; do not regenerate them merely to hide a failure.
The tunnel input tape, Q32.32 vectors, state hash contract, real fixed-step reducer and committed
physics goldens are available under `ru.rkhamatyarov.tunnel`. Live integration is still absent.
The recorded 2D ARM64 divergence informed the Q32.32 tunnel decision in
[ADR 0018](../../openspec/adr/0018-tunnel-numerical-substrate.md). [ADR 0019](../../openspec/adr/0019-tunnel-physics-mechanics.md)
implements that substrate. Local tunnel parity can be run with `determinismParity`; ARM64 tunnel
parity is still pending and must not be inferred from the 2D report or operation vectors. See
[`tunnel-tape.md`](tunnel-tape.md) and [`gate.md`](gate.md).
