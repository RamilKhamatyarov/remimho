package ru.rkhamatyarov.model

import io.quarkus.runtime.annotations.RegisterForReflection

@RegisterForReflection
data class AiOpponentConfig(
    val enabled: Boolean = true,
    val reactionDelayMs: Long = 240,
    val aimError: Double = 14.0,
    val predictionDepth: Int = 1,
    val aggression: Double = 0.30,
) {
    companion object {
        internal val REPLAY_INITIAL = AiOpponentConfig(true, 180L, 10.0, 1, 0.35)
    }
}
