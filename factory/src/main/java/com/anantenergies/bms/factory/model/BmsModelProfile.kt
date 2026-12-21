package com.anantenergies.bms.factory.model

/** How a board's settings are protected on the pack itself. */
enum class SettingsLock {
    /** Nothing on the pack refuses writes (binding is only on JBD's server). */
    NONE,

    /** The Bluetooth module checks a password or key before accepting writes. */
    MODULE_PASSWORD,
}

/**
 * One BMS model the factory app knows. A preset can only be applied to the model it was written
 * for, and only [writable] settings can ever be written to it.
 */
data class BmsModelProfile(
    val id: String,
    /** The board string from register 0x05 starts with this, e.g. `SP17S005P17S50A`. */
    val boardPrefix: String,
    /** The reply byte of the chip-type probe; `1` = new (`FA`) protocol. */
    val chipType: Int,
    val writable: Set<JbdSetting>,
    /** Read and shown, never written. */
    val readOnly: Set<JbdSetting>,
    /**
     * The address ranges read together, one request each. Copied from how the JBD app reads this
     * board: a read that spans two of its groups may be refused.
     */
    val readBlocks: List<IntRange>,
    val ratedDischargeAmps: Double,
    val lock: SettingsLock,
    val cellCount: Int,
    val chemistry: String,
    /** Function bits the app sets. Every other bit is kept as the board had it. */
    val functionBitsOn: Int,
    /** Function bits the app clears. */
    val functionBitsOff: Int,
    /** What staff do in the JBD app after a pass, shown on the pass screen. */
    val afterPass: String,
    /**
     * False until a real pack has been set and checked with this profile. Release builds treat an
     * unconfirmed board as unknown and write nothing; debug builds allow it for the first trial.
     */
    val confirmedOnHardware: Boolean,
) {
    init {
        require(writable.none { it in readOnly }) { "$id: a setting can't be both writable and read only" }
        require(writable.none { it in NEVER_WRITTEN }) { "$id: ${writable.filter { it in NEVER_WRITTEN }} must never be written" }
        val unread = (writable + readOnly).filter { setting -> readBlocks.none { setting.address in it } }
        require(unread.isEmpty()) { "$id: no read block covers $unread" }
        require((functionBitsOn or functionBitsOff) and ALLOWED_FUNCTION_BITS.inv() == 0) {
            "$id: only balance, charge balance, switch and RTC bits may change"
        }
        require(functionBitsOn and functionBitsOff == 0) { "$id: a function bit can't be both set and cleared" }
        require(functionBitsOn and NEEDED_FUNCTION_BITS == NEEDED_FUNCTION_BITS) { "$id: balance must be on, charge balance (never static)" }
    }

    fun matches(boardName: String, probedChipType: Int?): Boolean =
        boardName.trim().startsWith(boardPrefix) && probedChipType == chipType

    /** [functions] as the app writes them: this profile's bits set or cleared, the rest kept. */
    fun applyFunctionBits(functions: Int): Int = (functions or functionBitsOn) and functionBitsOff.inv() and 0xFFFF

    companion object {
        /** No profile may ever make these writable (CLAUDE.md, Factory app). */
        val NEVER_WRITTEN = setOf(
            JbdSetting.CELL_COUNT,
            JbdSetting.LEVEL2_OVER_CURRENT,
            JbdSetting.SHORT_CIRCUIT,
            JbdSetting.NTC_ENABLE,
        )

        /** The only function bits a profile may change (CLAUDE.md, Factory app, Write protocol). */
        const val ALLOWED_FUNCTION_BITS = JbdSetting.BALANCE_ON or JbdSetting.CHARGE_BALANCE or JbdSetting.SWITCH or JbdSetting.RTC

        private const val NEEDED_FUNCTION_BITS = JbdSetting.BALANCE_ON or JbdSetting.CHARGE_BALANCE
    }
}

object BmsModels {
    /** JBD SP17S005 (board string `SP17S005P17S50A`), 16S NMC, 60 A. No on-pack lock. */
    val SP17S005 = BmsModelProfile(
        id = "SP17S005",
        boardPrefix = "SP17S005",
        chipType = 1,
        // MOS high temperature (address 202) is refused by the real board (status 82): the board has no such
        // setting (owner, 2026-10-28), so the app neither reads nor writes it.
        writable = JbdSetting.entries.toSet() - BmsModelProfile.NEVER_WRITTEN - JbdSetting.MOS_HIGH_TEMP,
        readOnly = BmsModelProfile.NEVER_WRITTEN,
        // The JBD app v2.0.1's reads (BaseParamProtocol), all answered by the real board (2026-10-28 log).
        // Its 202–203 read is refused there.
        readBlocks = listOf(
            0..1, 2..3, 8..15, 16..23, 24..25, 26..27, 29..30, 31..31,
            34..37, 38..39, 40..43, 44..47, 48..51, 52..55, 106..111,
        ),
        ratedDischargeAmps = 60.0,
        lock = SettingsLock.NONE,
        cellCount = 16,
        chemistry = "NMC",
        functionBitsOn = JbdSetting.BALANCE_ON or JbdSetting.CHARGE_BALANCE,
        functionBitsOff = 0,
        afterPass = "Now bind this pack in the JBD app.",
        confirmedOnHardware = true,
    )

    /**
     * JBD DB20SA02 (board string `DB20SA02L2050A`), 16S NMC, 50 A / 60 A boards (settings card
     * "60V NMC — DB20SA02" Rev 4.0). The owner's 2026-12-20 Bluetooth log of the JBD app showed the
     * same frames as the SP17S005 and no password; the first real pack then took the whole card,
     * read back correctly, matched the card in the JBD app (Switch off, RTC on) and kept it all
     * through a power-cycle. The card's MOS high temperature is fixed by the board, so it isn't
     * written here either.
     */
    val DB20SA02 = SP17S005.copy(
        id = "DB20SA02",
        boardPrefix = "DB20SA02",
        // Card: Switch OFF, RTC ON (owner decision, 2026-12-20: the app writes them).
        functionBitsOn = JbdSetting.BALANCE_ON or JbdSetting.CHARGE_BALANCE or JbdSetting.RTC,
        functionBitsOff = JbdSetting.SWITCH,
        // The JBD app has no date/time option: it sets the BMS clock from the phone when it connects.
        afterPass = "Now open this pack in the JBD app (it sets the BMS clock from the phone), set the parameter password, then bind this pack.",
        // First real pack, 2026-12-20/21 (owner).
        confirmedOnHardware = true,
    )

    val all = listOf(SP17S005, DB20SA02)

    /**
     * The profile for a board, or null when the app doesn't know it (then nothing is written). An
     * unconfirmed profile only counts when [allowUnconfirmed] is set (debug builds).
     */
    fun identify(
        boardName: String,
        chipType: Int?,
        allowUnconfirmed: Boolean = false,
        profiles: List<BmsModelProfile> = all,
    ): BmsModelProfile? = profiles.firstOrNull { it.matches(boardName, chipType) && (it.confirmedOnHardware || allowUnconfirmed) }
}
