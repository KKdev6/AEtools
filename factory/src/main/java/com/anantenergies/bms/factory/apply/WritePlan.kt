package com.anantenergies.bms.factory.apply

import com.anantenergies.bms.factory.model.BmsModelProfile
import com.anantenergies.bms.factory.model.JbdSetting
import com.anantenergies.bms.factory.model.PackModel

/** One register the plan writes: [current] is what the board had before, if it was read. */
data class PlannedWrite(val setting: JbdSetting, val raw: Int, val current: Int?) {
    val changes: Boolean get() = current != raw
}

/**
 * Everything that will be written to one pack, worked out from its pack model and the board's
 * current values. Nothing is sent until it is applied.
 */
class WritePlan private constructor(
    val profile: BmsModelProfile,
    val pack: PackModel,
    /** All of the board's settings before anything was written. */
    val backup: Map<JbdSetting, Int>,
    val writes: List<PlannedWrite>,
) {
    companion object {
        fun create(profile: BmsModelProfile, pack: PackModel, backup: Map<JbdSetting, Int>): WritePlan {
            val preset = pack.preset
            require(preset.model == profile) { "${preset.name} is for ${preset.model.id}, not ${profile.id}" }
            val functions = requireNotNull(backup[JbdSetting.FUNCTIONS]) { "Function bits weren't read" }

            val values = preset.values.mapValues { (setting, value) -> setting.encoding.toRaw(value) } +
                mapOf(
                    JbdSetting.DESIGN_CAPACITY to JbdSetting.DESIGN_CAPACITY.encoding.toRaw(pack.capacityAh),
                    JbdSetting.CYCLE_CAPACITY to JbdSetting.CYCLE_CAPACITY.encoding.toRaw(pack.capacityAh),
                    // Only the profile's bits change: balance on and charge balance (never static) on every
                    // board, plus Switch off and RTC on where the card says so.
                    JbdSetting.FUNCTIONS to profile.applyFunctionBits(functions),
                )
            val writes = values.entries
                .sortedBy { it.key.address }
                .map { (setting, raw) -> PlannedWrite(setting, raw, backup[setting]) }
            return WritePlan(profile, pack, backup, writes)
        }
    }
}
