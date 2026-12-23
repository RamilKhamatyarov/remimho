package ru.rkhamatyarov.service.mvi

/** Pure combo evaluations over the bounded contact history. */
internal object ComboMechanics {
    fun isGiveAndGo(
        ledger: TouchLedger,
        side: PaddleSide,
        elapsedNs: Long,
        config: Combo,
    ): Boolean {
        if (!config.enabled) return false
        val contacts = collapseDuplicates(ledger.entries).takeLast(2)
        if (contacts.size != 2) return false
        val (paddle, line) = contacts
        return paddle.source == TouchSource.PADDLE && paddle.ownerSide == side &&
            line.source == TouchSource.DRAWN_LINE && line.ownerSide == side &&
            paddle.isFresh(elapsedNs, config.giveAndGoWindowNs) &&
            line.elapsedNs in paddle.elapsedNs..elapsedNs
    }

    /** Returns zero unless the recent uninterrupted suffix qualifies for Tic-Tac-Toe scoring. */
    fun superGoalChainLength(
        ledger: TouchLedger,
        side: PaddleSide,
        elapsedNs: Long,
        config: Combo,
    ): Int {
        if (!config.enabled) return 0
        val chain = ownedSuffix(ledger, side, elapsedNs, config.superGoalWindowNs)
        if (chain.size < config.superGoalThreshold) return 0
        if (chain.none { it.source == TouchSource.PADDLE }) return 0
        if (chain.none { it.source == TouchSource.DRAWN_LINE }) return 0
        return chain.size
    }

    fun hockeyGoalChainLength(
        ledger: TouchLedger,
        side: PaddleSide,
        elapsedNs: Long,
        config: Combo,
    ): Int {
        val settings = config.hockeyGoal ?: return 0
        if (!config.enabled) return 0
        val chain = ownedSuffix(ledger, side, elapsedNs, settings.windowNs)
        if (chain.none { it.source == TouchSource.PADDLE }) return 0
        val lineCount = chain.filter { it.source == TouchSource.DRAWN_LINE }.distinctBy { it.identifier }.size
        return if (lineCount >= settings.threshold) lineCount else 0
    }

    private fun ownedSuffix(
        ledger: TouchLedger,
        side: PaddleSide,
        elapsedNs: Long,
        windowNs: Long,
    ): List<PuckTouch> =
        collapseDuplicates(
            ledger.entries
                .asReversed()
                .takeWhile { it.isFresh(elapsedNs, windowNs) && (it.isOwnedBy(side) || it.isNeutral()) }
                .asReversed()
                .filterNot { it.isNeutral() },
        )

    private fun collapseDuplicates(contacts: List<PuckTouch>): List<PuckTouch> =
        contacts.fold(emptyList()) { result, contact ->
            val previous = result.lastOrNull()
            if (previous?.source == contact.source && previous.ownerSide == contact.ownerSide &&
                previous.identifier == contact.identifier
            ) {
                result
            } else {
                result + contact
            }
        }

    private fun PuckTouch.isOwnedBy(side: PaddleSide): Boolean =
        ownerSide == side && (source == TouchSource.PADDLE || source == TouchSource.DRAWN_LINE)

    private fun PuckTouch.isNeutral(): Boolean =
        ownerSide == null && (source == TouchSource.POWER_UP || source == TouchSource.BUMPER)

    private fun PuckTouch.isFresh(
        elapsedNs: Long,
        windowNs: Long,
    ): Boolean = this.elapsedNs >= 0L && elapsedNs >= this.elapsedNs && elapsedNs - this.elapsedNs <= windowNs
}
