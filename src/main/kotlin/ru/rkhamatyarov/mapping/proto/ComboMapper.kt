package ru.rkhamatyarov.mapping.proto

import ru.rkhamatyarov.service.mvi.Combo
import ru.rkhamatyarov.service.mvi.HockeyGoal
import ru.rkhamatyarov.proto.Combo as ProtoCombo

fun Combo.toProto(): ProtoCombo =
    ProtoCombo
        .newBuilder()
        .setEnabled(enabled)
        .setGiveAndGoMultiplier(giveAndGoMultiplier)
        .setMaximumRawSpeed(maximumRawSpeed)
        .setGiveAndGoWindowNs(giveAndGoWindowNs)
        .setSuperGoalThreshold(superGoalThreshold)
        .setSuperGoalWindowNs(superGoalWindowNs)
        .apply {
            this@toProto.hockeyGoal?.let {
                setHockeyGoal(
                    ProtoCombo.HockeyGoal.newBuilder()
                        .setThreshold(it.threshold)
                        .setWindowNs(it.windowNs)
                        .setPoints(it.points),
                )
            }
        }
        .build()

fun ProtoCombo.toDomain(): Combo =
    Combo(
        enabled = enabled,
        giveAndGoMultiplier = giveAndGoMultiplier,
        maximumRawSpeed = maximumRawSpeed,
        giveAndGoWindowNs = giveAndGoWindowNs,
        superGoalThreshold = superGoalThreshold,
        superGoalWindowNs = superGoalWindowNs,
        hockeyGoal = hockeyGoal.takeIf { hasHockeyGoal() }?.let { HockeyGoal(it.threshold, it.windowNs, it.points) },
    )
