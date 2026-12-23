package ru.rkhamatyarov.service.mvi

enum class PaddleSide {
    A,
    B,
    ;

    /** The side defending the goal that this side scores into. */
    fun opponent(): PaddleSide = if (this == A) B else A
}

enum class PaddleContactAxis {
    FACE,
    EDGE,
}

sealed interface MviDomainEvent {
    data class GiveAndGoCompleted(
        val side: PaddleSide,
    ) : MviDomainEvent

    data class SuperGoalScored(
        val side: PaddleSide,
        val chainLength: Int,
    ) : MviDomainEvent

    data class HockeyGoalScored(
        val side: PaddleSide,
        val chainLength: Int,
        val points: Int,
    ) : MviDomainEvent

    data class PaddleHit(
        val side: PaddleSide,
        val axis: PaddleContactAxis = PaddleContactAxis.FACE,
    ) : MviDomainEvent

    data object LineDeflect : MviDomainEvent

    data class OneTimerFired(
        val side: PaddleSide,
        val incomingSpeed: Double,
        val multiplier: Double,
        val elapsedNs: Long,
    ) : MviDomainEvent
}

object MviDomainEvents {
    private val events = ThreadLocal<MutableList<MviDomainEvent>?>()

    fun record(event: MviDomainEvent) {
        events.get()?.add(event)
    }

    fun <T> capture(block: () -> T): CapturedResult<T> {
        val previous = events.get()
        val captured = mutableListOf<MviDomainEvent>()
        events.set(captured)
        return try {
            CapturedResult(block(), captured.toList())
        } finally {
            if (previous == null) {
                events.remove()
            } else {
                events.set(previous)
            }
        }
    }
}

data class CapturedResult<T>(
    val value: T,
    val events: List<MviDomainEvent>,
)
