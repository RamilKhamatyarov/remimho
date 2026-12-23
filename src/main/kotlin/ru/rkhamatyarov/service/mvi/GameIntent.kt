package ru.rkhamatyarov.service.mvi

sealed interface GameIntent {
    data class Reliable(
        val action: GameAction,
    ) : GameIntent

    data class Ephemeral(
        val event: EphemeralEvent,
    ) : GameIntent
}

sealed interface EphemeralEvent {
    data class GiveAndGoCompleted(
        val side: PaddleSide,
    ) : EphemeralEvent

    data class SuperGoalScored(
        val side: PaddleSide,
        val chainLength: Int,
    ) : EphemeralEvent

    data class HockeyGoalScored(
        val side: PaddleSide,
        val chainLength: Int,
        val points: Int,
    ) : EphemeralEvent

    data class LineDraft(
        val lineId: String,
        val x: Double,
        val y: Double,
    ) : EphemeralEvent

    data class LineFinished(
        val lineId: String,
    ) : EphemeralEvent

    data class EraseLineDraft(
        val lineId: String,
    ) : EphemeralEvent

    data class CursorMove(
        val playerId: String,
        val x: Double,
        val y: Double,
    ) : EphemeralEvent

    data class OneTimerFired(
        val side: PaddleSide,
        val incomingSpeed: Double,
        val multiplier: Double,
        val elapsedNs: Long,
    ) : EphemeralEvent
}
