package ru.rkhamatyarov.service.mvi

/** Replay-owned balance settings; missing historical settings disable the mechanics. */
data class Combo(
    val enabled: Boolean = true,
    val giveAndGoMultiplier: Double = 2.5,
    val maximumRawSpeed: Double = 800.0,
    val giveAndGoWindowNs: Long = 3_000_000_000L,
    val superGoalThreshold: Int = 4,
    val superGoalWindowNs: Long = 10_000_000_000L,
    val hockeyGoal: HockeyGoal? = null,
) {
    init {
        require(giveAndGoMultiplier.isFinite() && giveAndGoMultiplier >= 1.0)
        require(maximumRawSpeed.isFinite() && maximumRawSpeed > 0.0)
        require(giveAndGoWindowNs >= 0L && superGoalWindowNs >= 0L)
        require(superGoalThreshold in 2..TouchLedger.MAX_ENTRIES)
    }

    companion object {
        val DISABLED = Combo(enabled = false)
    }
}

data class HockeyGoal(
    val threshold: Int = 5,
    val windowNs: Long = 10_000_000_000L,
    val points: Int = 3,
) {
    init {
        require(threshold in 2 until TouchLedger.MAX_ENTRIES) { "Invalid Hockey Goal threshold: $threshold" }
        require(windowNs >= 0L) { "Invalid Hockey Goal window: $windowNs" }
        require(points >= 1) { "Invalid Hockey Goal points: $points" }
    }
}
