package ru.rkhamatyarov.replay

import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.config.inject.ConfigProperty
import ru.rkhamatyarov.mapping.proto.toDelta
import ru.rkhamatyarov.mapping.proto.toDomain
import ru.rkhamatyarov.model.AiOpponentConfig
import ru.rkhamatyarov.proto.ReplayFile
import ru.rkhamatyarov.service.mvi.CapturedResult
import ru.rkhamatyarov.service.mvi.Combo
import ru.rkhamatyarov.service.mvi.GameAction
import ru.rkhamatyarov.service.mvi.GameIntent
import ru.rkhamatyarov.service.mvi.MviDomainEvent
import ru.rkhamatyarov.service.mvi.MviDomainEvents
import ru.rkhamatyarov.service.mvi.MviGameState
import ru.rkhamatyarov.service.mvi.PhysicsRules
import ru.rkhamatyarov.service.mvi.reduceReplay
import ru.rkhamatyarov.service.turbo.TurboBoostStrategy
import ru.rkhamatyarov.service.turbo.TurboSnapshot

@ApplicationScoped
class HeadlessReplayImporter {
    @ConfigProperty(name = "remimho.replay.snapshot-interval-frames", defaultValue = "60")
    var snapshotIntervalFrames: Int = 60

    fun import(replayFile: ReplayFile): HeadlessImportResult = importInternal(replayFile).result

    fun importSampledStates(
        replayFile: ReplayFile,
        sampleEveryFrames: Int,
    ): List<MviGameState> {
        require(sampleEveryFrames > 0) { "sampleEveryFrames must be positive" }
        return importInternal(replayFile, sampleEveryFrames).sampledStates
    }

    /** Diagnostic import: [observer] sees the state after every reduced intent. Not used by live rooms. */
    fun importObserved(
        replayFile: ReplayFile,
        observer: ReplayObserver,
    ): HeadlessImportResult = importInternal(replayFile, observer = observer).result

    private fun importInternal(
        replayFile: ReplayFile,
        sampleEveryFrames: Int? = null,
        observer: ReplayObserver? = null,
    ): HeadlessImportRun {
        val rules = PhysicsRules.fromReplayVersion(replayFile.version)
        var startingState =
            if (replayFile.hasStartingState()) {
                ReplayConverter.snapshotToState(replayFile.startingState)
            } else {
                MviGameState(combo = Combo.DISABLED, aiConfig = AiOpponentConfig.REPLAY_INITIAL)
            }
        if (replayFile.hasCombo()) {
            startingState = startingState.copy(combo = replayFile.combo.toDomain())
        }
        if (replayFile.hasOneTimerConfig()) {
            startingState =
                startingState.copy(
                    oneTimerConfig = ReplayConverter.oneTimerConfigFromProto(replayFile.oneTimerConfig),
                )
        }

        var state = startingState
        val turboBoostStrategy = TurboBoostStrategy()
        val snapshots = mutableListOf<Pair<Long, ByteArray>>()
        val sampledStates = mutableListOf<MviGameState>()
        val oneTimerHighlights = mutableListOf<MviDomainEvent.OneTimerFired>()
        val comboHighlights = mutableListOf<MviDomainEvent>()
        var frameIndex = 0
        if (sampleEveryFrames != null) sampledStates.add(state)

        for (replayIntent in replayFile.intentsList) {
            val (intent, intentElapsedNs) = ReplayConverter.fromProto(replayIntent)
            val elapsedNs =
                if (intentElapsedNs > 0L) {
                    intentElapsedNs
                } else {
                    (state.elapsedSeconds * 1_000_000_000L).toLong()
                }
            turboBoostStrategy.onAction(intent.action, elapsedNs)

            val captured = getCaptured(rules, state, intent)

            state = captured.value
            oneTimerHighlights += captured.events.filterIsInstance<MviDomainEvent.OneTimerFired>()
            comboHighlights +=
                captured.events.filter {
                    it is MviDomainEvent.GiveAndGoCompleted ||
                        it is MviDomainEvent.SuperGoalScored || it is MviDomainEvent.HockeyGoalScored
                }
            turboBoostStrategy.onEvents(captured.events, elapsedNs)
            frameIndex++
            observer?.onReduced(frameIndex, intent.action, state)
            if (frameIndex % snapshotIntervalFrames == 0) {
                val logicalNs = (state.elapsedSeconds * 1_000_000_000L).toLong()
                snapshots.add(logicalNs to state.toDelta().toByteArray())
            }
            if (sampleEveryFrames != null && frameIndex % sampleEveryFrames == 0) {
                sampledStates.add(state)
            }
        }

        return HeadlessImportRun(
            result =
                HeadlessImportResult(
                    finalState = state,
                    snapshots = snapshots,
                    frameCount = frameIndex,
                    turboSnapshot = turboBoostStrategy.snapshot((state.elapsedSeconds * 1_000_000_000L).toLong()),
                    oneTimerHighlights = oneTimerHighlights,
                    comboHighlights = comboHighlights,
                ),
            sampledStates = sampledStates,
        )
    }

    private fun getCaptured(
        rules: PhysicsRules,
        state: MviGameState,
        intent: GameIntent.Reliable,
    ): CapturedResult<MviGameState> =
        MviDomainEvents.capture {
            reduceReplay(state, intent.action, rules)
        }
}

/** Receives each reduced intent of a headless import, for hashing and tracing. */
fun interface ReplayObserver {
    fun onReduced(
        frameIndex: Int,
        action: GameAction,
        state: MviGameState,
    )
}

private data class HeadlessImportRun(
    val result: HeadlessImportResult,
    val sampledStates: List<MviGameState>,
)

data class HeadlessImportResult(
    val finalState: MviGameState,
    val snapshots: List<Pair<Long, ByteArray>>,
    val frameCount: Int,
    val turboSnapshot: TurboSnapshot = TurboSnapshot.initial(),
    val oneTimerHighlights: List<MviDomainEvent.OneTimerFired> = emptyList(),
    val comboHighlights: List<MviDomainEvent> = emptyList(),
)
