package ru.rkhamatyarov.service

import jakarta.annotation.PreDestroy
import jakarta.enterprise.context.ApplicationScoped
import jakarta.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.jboss.logging.Logger
import ru.rkhamatyarov.config.ComboSettings
import ru.rkhamatyarov.service.mvi.Combo
import ru.rkhamatyarov.service.mvi.EphemeralEvent
import ru.rkhamatyarov.service.mvi.GameAction
import ru.rkhamatyarov.service.mvi.GameIntent
import ru.rkhamatyarov.service.mvi.MviDomainEvent
import ru.rkhamatyarov.service.mvi.MviDomainEvents
import ru.rkhamatyarov.service.mvi.MviGameState
import ru.rkhamatyarov.service.mvi.PaddleSide
import ru.rkhamatyarov.service.mvi.reduce
import ru.rkhamatyarov.service.tunnel.LiveTunnelTape
import ru.rkhamatyarov.service.tunnel.TunnelMatch
import ru.rkhamatyarov.service.turbo.TurboBoostStrategy
import ru.rkhamatyarov.service.turbo.TurboHistory
import ru.rkhamatyarov.service.turbo.TurboHudState
import ru.rkhamatyarov.service.turbo.TurboSnapshot
import ru.rkhamatyarov.telemetry.CaptureRecorder
import ru.rkhamatyarov.telemetry.DisabledCapture
import ru.rkhamatyarov.telemetry.MonitoredMailbox
import ru.rkhamatyarov.telemetry.MonitoredReducer
import ru.rkhamatyarov.telemetry.PaddleDiagnostics
import ru.rkhamatyarov.telemetry.RoomCapture
import ru.rkhamatyarov.tunnel.TunnelSide
import java.util.concurrent.ConcurrentHashMap

enum class MatchMode { TWO_D, TUNNEL }

internal enum class TunnelSwitchError { TUNNEL_DISABLED, ROOM_NOT_IDLE }

class GameRoom(
    val id: String,
    val history: StateHistory = StateHistory(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val mailbox: ActorMailbox<GameIntent> = MonitoredMailbox(INTENT_BUFFER_CAPACITY),
    private val reducer: (MviGameState, GameAction) -> MviGameState = ::reduce,
    private val turboBoostStrategy: TurboBoostStrategy = TurboBoostStrategy(),
    private val powerUpEscalationStrategy: PowerUpEscalationStrategy = PowerUpEscalationStrategy(roomId = id),
    private val botController: BotController = BotController(roomId = id),
    private val autoPowerUpsEnabled: Boolean = true,
    private val replayLogCapacity: Int = DEFAULT_REPLAY_LOG_CAPACITY,
    combo: Combo = Combo(),
    val captureRecorder: RoomCapture = DisabledCapture,
    private val paddleDiagnostics: (String, MviGameState, MviGameState, GameAction) -> Unit = PaddleDiagnostics::record,
    private val tunnelEnabled: Boolean = false,
    initialMode: MatchMode = MatchMode.TWO_D,
) {
    private val log = Logger.getLogger(GameRoom::class.java)
    private var diagnosticsFailed = false
    internal val initialState = MviGameState(combo = combo)
    private val mutableReliableState = MutableStateFlow(initialState)
    private val mutableEphemeralEvents =
        MutableSharedFlow<EphemeralEvent>(
            replay = 0,
            extraBufferCapacity = EPHEMERAL_BUFFER_CAPACITY,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    private val mutableStateFlow =
        MutableSharedFlow<ByteArray>(
            replay = 0,
            extraBufferCapacity = STATE_BUFFER_CAPACITY,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    private val replayLog = ArrayDeque<GameIntent.Reliable>(replayLogCapacity)
    private val humanSideCounts = mutableMapOf<PaddleSide, Int>()
    private val humanSideLock = Any()
    private val matchLock = Any()
    private var matchStarted = false
    private var closed = false
    private val mutableTunnel =
        MutableStateFlow(if (initialMode == MatchMode.TUNNEL) newTunnelMatch() else null)
    private val tunnelWakeups = if (tunnelEnabled) Channel<Long>(Channel.CONFLATED) else null
    private var lastWakeNs: Long? = null
    internal val tunnel = mutableTunnel.asStateFlow()
    val mode: MatchMode
        get() = if (tunnel.value == null) MatchMode.TWO_D else MatchMode.TUNNEL

    val turboHistory = TurboHistory()
    val reliableState: StateFlow<MviGameState> = mutableReliableState.asStateFlow()
    val ephemeralEvents: SharedFlow<EphemeralEvent> = mutableEphemeralEvents.asSharedFlow()
    val stateFlow: SharedFlow<ByteArray> = mutableStateFlow.asSharedFlow()
    val turboState: StateFlow<TurboHudState> = turboBoostStrategy.hudState
    val mailboxDepth: Int
        get() = mailbox.depth

    init {
        require(initialMode != MatchMode.TUNNEL || tunnelEnabled) { "TUNNEL_DISABLED" }
        tunnelWakeups?.let { wakeups ->
            scope.launch {
                for (elapsed in wakeups) tunnel.value?.advance(elapsed)
            }
        }
        scope.launch {
            while (true) {
                val intent = mailbox.receive() ?: break
                synchronized(matchLock) {
                    if (!closed && mode == MatchMode.TWO_D) apply(intent)
                }
            }
        }
    }

    fun dispatch(intent: GameIntent): Boolean =
        when (intent) {
            is GameIntent.Reliable -> dispatchReliable(intent)
            is GameIntent.Ephemeral -> emitEphemeral(intent.event)
        }

    private fun dispatchReliable(intent: GameIntent.Reliable): Boolean =
        synchronized(matchLock) {
            val waitingForInput = tunnelEnabled && !matchStarted
            if (closed || mode == MatchMode.TUNNEL || waitingForInput && intent.action is GameAction.Tick) {
                return@synchronized false
            }
            mailbox.trySend(intent).also { accepted ->
                if (accepted && intent.action !is GameAction.Tick) {
                    matchStarted = intent.action != GameAction.Reset
                }
            }
        }

    internal fun wakeTunnel(now: Long) {
        if (mode != MatchMode.TUNNEL) return
        val previous = lastWakeNs
        lastWakeNs = now
        if (previous != null) tunnelWakeups?.trySend((now - previous).coerceAtLeast(0L))
    }

    fun emitEphemeral(event: EphemeralEvent): Boolean = mode == MatchMode.TWO_D && mutableEphemeralEvents.tryEmit(event)

    internal fun switchToTunnel(reset: Boolean = false): TunnelSwitchError? =
        synchronized(matchLock) {
            when {
                !tunnelEnabled -> TunnelSwitchError.TUNNEL_DISABLED
                closed || mode != MatchMode.TWO_D || matchStarted && !reset -> TunnelSwitchError.ROOM_NOT_IDLE
                else -> {
                    matchStarted = false
                    lastWakeNs = null
                    mutableTunnel.value = newTunnelMatch(switchedFromTwoD = true)
                    null
                }
            }
        }

    private fun newTunnelMatch(switchedFromTwoD: Boolean = false) =
        TunnelMatch(
            isHuman = { isHumanControlled(if (it == TunnelSide.A) PaddleSide.A else PaddleSide.B) },
            tape = LiveTunnelTape(switchedFromTwoD = switchedFromTwoD),
        )

    fun registerHumanSide(side: PaddleSide) =
        synchronized(humanSideLock) {
            humanSideCounts[side] = (humanSideCounts[side] ?: 0) + 1
        }

    fun unregisterHumanSide(side: PaddleSide) =
        synchronized(humanSideLock) {
            val remaining = (humanSideCounts[side] ?: 0) - 1
            if (remaining > 0) {
                humanSideCounts[side] = remaining
            } else {
                humanSideCounts.remove(side)
            }
        }

    fun isHumanControlled(side: PaddleSide): Boolean = synchronized(humanSideLock) { (humanSideCounts[side] ?: 0) > 0 }

    fun getReplayLog(): List<GameIntent.Reliable> = synchronized(replayLog) { replayLog.toList() }

    fun tryEmit(bytes: ByteArray): Boolean = mutableStateFlow.tryEmit(bytes)

    fun turboSnapshot(): TurboSnapshot = turboBoostStrategy.snapshot(currentElapsedNs())

    fun restoreTurbo(snapshot: TurboSnapshot) = turboBoostStrategy.restore(snapshot)

    fun shutdown() {
        synchronized(matchLock) {
            closed = true
            tunnel.value?.close()
        }
        mailbox.close()
        tunnelWakeups?.close()
        scope.cancel()
    }

    private fun apply(intent: GameIntent) {
        when (intent) {
            is GameIntent.Reliable -> applyReliable(intent)
            is GameIntent.Ephemeral -> mutableEphemeralEvents.tryEmit(intent.event)
        }
    }

    private fun applyReliable(intent: GameIntent.Reliable) {
        val action = enrichAction(intent.action)
        val effectiveIntent = GameIntent.Reliable(action)
        val elapsedNs = actionElapsedNs(action)
        turboBoostStrategy.onAction(action, elapsedNs)
        appendReplayIntent(effectiveIntent)

        val before = mutableReliableState.value
        val captured = MviDomainEvents.capture { reducer(before, action) }
        mutableReliableState.value = captured.value
        if (!diagnosticsFailed) {
            runCatching {
                if (captureRecorder.enabled) {
                    captureRecorder.record(
                        before = before,
                        after = captured.value,
                        action = action,
                        humanSides = PaddleSide.entries.filter(::isHumanControlled),
                        domainEvents = captured.events,
                    )
                }
                paddleDiagnostics(id, before, captured.value, action)
            }.onFailure { failure ->
                diagnosticsFailed = true
                log.error("Room diagnostics disabled after failure; gameplay continues", failure)
            }
        }
        turboBoostStrategy.onEvents(captured.events, elapsedNs)
        captured.events.filterIsInstance<MviDomainEvent.OneTimerFired>().forEach(::emitOneTimerFeedback)
        captured.events.forEach(::emitComboFeedback)
        resetBotControllerAfter(action)
        spawnPowerUpAfterTick(action)
        actBotAfterTick(action)
    }

    private fun enrichAction(action: GameAction): GameAction =
        when (action) {
            is GameAction.Tick -> {
                val elapsedNs = action.elapsedNs
                action.copy(
                    playerAControlledByHuman = isHumanControlled(PaddleSide.A),
                    turboSpeedMultiplier = turboBoostStrategy.speedMultiplier(elapsedNs),
                )
            }

            is GameAction.ActivateTurbo -> {
                action.copy(elapsedNs = action.elapsedNs.takeIf { it > 0L } ?: currentElapsedNs())
            }

            else -> {
                action
            }
        }

    private fun appendReplayIntent(intent: GameIntent.Reliable) =
        synchronized(replayLog) {
            if (intent.action is GameAction.RestoreSnapshot) replayLog.clear()
            if (replayLog.size >= replayLogCapacity) replayLog.removeFirst()
            replayLog.addLast(intent)
        }

    private fun actionElapsedNs(action: GameAction): Long =
        when (action) {
            is GameAction.Tick -> action.elapsedNs
            is GameAction.ActivateTurbo -> action.elapsedNs.takeIf { it > 0L } ?: currentElapsedNs()
            else -> currentElapsedNs()
        }

    private fun currentElapsedNs(): Long = (reliableState.value.elapsedSeconds * 1_000_000_000L).toLong()

    private fun emitOneTimerFeedback(event: MviDomainEvent.OneTimerFired) {
        emitEphemeral(
            EphemeralEvent.OneTimerFired(
                side = event.side,
                incomingSpeed = event.incomingSpeed,
                multiplier = event.multiplier,
                elapsedNs = event.elapsedNs,
            ),
        )
    }

    private fun emitComboFeedback(event: MviDomainEvent) {
        when (event) {
            is MviDomainEvent.GiveAndGoCompleted -> {
                emitEphemeral(EphemeralEvent.GiveAndGoCompleted(event.side))
            }

            is MviDomainEvent.HockeyGoalScored -> {
                emitEphemeral(EphemeralEvent.HockeyGoalScored(event.side, event.chainLength, event.points))
            }

            is MviDomainEvent.SuperGoalScored -> {
                emitEphemeral(
                    EphemeralEvent.SuperGoalScored(event.side, event.chainLength),
                )
            }

            else -> {
            }
        }
    }

    private fun spawnPowerUpAfterTick(action: GameAction) {
        if (!autoPowerUpsEnabled || action !is GameAction.Tick) return
        val elapsedNs = action.elapsedNs.takeIf { it > 0L } ?: currentElapsedNs()
        val powerUp = powerUpEscalationStrategy.nextSpawn(reliableState.value, elapsedNs) ?: return
        applyReliable(GameIntent.Reliable(GameAction.SpawnPowerUp(powerUp)))
    }

    private fun actBotAfterTick(action: GameAction) {
        if (action !is GameAction.Tick) return
        if (isHumanControlled(PaddleSide.A)) {
            botController.reset()
            return
        }
        val elapsedNs = action.elapsedNs.takeIf { it > 0L } ?: currentElapsedNs()
        val state = reliableState.value
        val botAction = botController.nextCombination(state, elapsedNs) ?: botController.nextMove(state, elapsedNs)
        botAction?.let { applyReliable(GameIntent.Reliable(it)) }
    }

    private fun resetBotControllerAfter(action: GameAction) {
        when (action) {
            GameAction.Reset, is GameAction.RestoreSnapshot -> botController.resetMatch()
            is GameAction.ApplyAiConfig -> botController.reset()
            else -> Unit
        }
    }

    companion object {
        private const val INTENT_BUFFER_CAPACITY = 64
        private const val STATE_BUFFER_CAPACITY = 3
        private const val EPHEMERAL_BUFFER_CAPACITY = 64
        const val DEFAULT_REPLAY_LOG_CAPACITY = 54_000
    }
}

@ApplicationScoped
class RoomRegistry
    @Inject
    constructor(
        private val monitoredReducer: MonitoredReducer,
        private val comboSettings: ComboSettings = ComboSettings(),
    ) {
        constructor() : this(MonitoredReducer())

        @ConfigProperty(
            name = "remimho.rooms.replay-log-capacity",
            defaultValue = "54000",
        )
        var replayLogCapacity: Int = GameRoom.DEFAULT_REPLAY_LOG_CAPACITY

        @ConfigProperty(name = "remimho.capture.enabled", defaultValue = "true")
        var captureEnabled: Boolean = true

        @ConfigProperty(name = "remimho.tunnel.enabled", defaultValue = "true")
        var tunnelEnabled: Boolean = true

        private val rooms = ConcurrentHashMap<String, GameRoom>()

        fun get(
            roomId: String,
            mode: MatchMode = MatchMode.TWO_D,
        ): GameRoom = rooms.computeIfAbsent(roomId.ifBlank { DEFAULT_ROOM_ID }) { createRoom(it, mode) }

        private fun createRoom(
            id: String,
            mode: MatchMode,
        ): GameRoom =
            GameRoom(
                id = id,
                mailbox = MonitoredMailbox(),
                reducer = monitoredReducer.wrap(::reduce),
                replayLogCapacity = replayLogCapacity,
                combo = comboSettings.snapshot(),
                captureRecorder = if (captureEnabled) CaptureRecorder() else DisabledCapture,
                tunnelEnabled = tunnelEnabled,
                initialMode = mode,
            )

        fun activeRooms(): Collection<GameRoom> = rooms.values

        fun find(roomId: String): GameRoom? = rooms[roomId]

        fun roomCount(): Int = rooms.size

        @PreDestroy
        fun shutdown() {
            rooms.values.forEach { it.shutdown() }
            rooms.clear()
        }

        companion object {
            const val DEFAULT_ROOM_ID = "default"
        }
    }
