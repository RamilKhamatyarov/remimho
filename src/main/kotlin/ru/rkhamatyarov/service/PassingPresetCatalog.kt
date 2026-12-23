package ru.rkhamatyarov.service

import ru.rkhamatyarov.api.v1.payload.CombinationLineRequest
import ru.rkhamatyarov.api.v1.payload.CombinationRequest
import ru.rkhamatyarov.mapping.toAction
import ru.rkhamatyarov.service.mvi.GameAction
import ru.rkhamatyarov.service.mvi.MviGameState
import ru.rkhamatyarov.service.mvi.PaddleSide
import tools.jackson.module.kotlin.jacksonObjectMapper

internal object PassingPresetCatalog {
    private const val POWER_PLAY = "power-play"
    private const val RESOURCE = "/META-INF/resources/data/passing-combinations.json"

    private val powerPlay: CombinationRequest by lazy {
        val mapper = jacksonObjectMapper()
        val stream = checkNotNull(javaClass.getResourceAsStream(RESOURCE)) { "Missing passing preset catalog" }
        val preset = stream.use { mapper.readTree(it) }.single { it.path("id").stringValue() == POWER_PLAY }
        val lines =
            preset.path("lines").iterator().asSequence().map {
                mapper.treeToValue(it, CombinationLineRequest::class.java)
            }.toList()
        CombinationRequest(id = POWER_PLAY, lines = lines)
    }

    fun powerPlay(
        side: PaddleSide,
        state: MviGameState,
        elapsedNs: Long,
    ): GameAction.ApplyCombination = powerPlay.toAction(side, state, "bot:$POWER_PLAY:${side.name}:$elapsedNs")
}
