package ru.rkhamatyarov.util

import ru.rkhamatyarov.config.ComboSettings
import ru.rkhamatyarov.proto.ReplayFile
import ru.rkhamatyarov.replay.ReplayConverter
import ru.rkhamatyarov.service.mvi.MviGameState
import ru.rkhamatyarov.service.mvi.MviPuck
import ru.rkhamatyarov.service.mvi.NO_RALLY_SPEED
import ru.rkhamatyarov.service.mvi.PhysicsRules
import java.nio.file.Files
import java.nio.file.Path

object HockeyGoalBrowserFixtures {
    @JvmStatic
    fun main(args: Array<String>) {
        val directory = Files.createDirectories(Path.of(args.single()))
        val start = MviGameState(paused = true, speedConfig = NO_RALLY_SPEED, combo = ComboSettings().snapshot())
        write(
            directory,
            "custom-return",
            start.copy(
                puck = MviPuck(x = 769.0, vx = 350.0, vy = 0.0),
                aiConfig = start.aiConfig.copy(enabled = false),
            ),
        )
        // The first tick advances the puck but leaves the paddle return for after the bot's placement pause.
        write(directory, "bot-return", start.copy(puck = MviPuck(x = 40.0, vx = -350.0, vy = 0.0)))
    }

    private fun write(
        directory: Path,
        name: String,
        start: MviGameState,
    ) {
        val replay =
            ReplayFile.newBuilder()
                .setRoomId(name)
                .setVersion(PhysicsRules.CURRENT.replayVersion)
                .setStartingState(ReplayConverter.stateToSnapshot(start))
                .build()
        Files.write(directory.resolve("$name.replay"), replay.toByteArray())
    }
}
