package com.anantenergies.bms.factory.model

import com.anantenergies.bms.drivers.jbd.JbdFrame
import com.anantenergies.bms.drivers.jbd.JbdParser
import com.anantenergies.bms.factory.model.JbdSetting.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetsTest {

    @Test
    fun `encodings match the board's units`() {
        assertEquals(4200, Encoding.MILLIVOLTS.toRaw(4.20))
        assertEquals(6700, Encoding.TEN_MILLIVOLTS.toRaw(67.0))
        assertEquals(2000, Encoding.TEN_MILLIAMPS.toRaw(20.0))
        assertEquals(0xE890, Encoding.NEGATIVE_TEN_MILLIAMPS.toRaw(60.0))
        assertEquals(3271, Encoding.DECIKELVIN.toRaw(54.0))
        assertEquals(2581, Encoding.DECIKELVIN.toRaw(-15.0))
        assertEquals(2850, Encoding.TEN_MILLIAMP_HOURS.toRaw(28.5))
        assertEquals(15, Encoding.MILLIVOLTS.toRaw(0.015))
    }

    @Test
    fun `encodings round-trip`() {
        Encoding.entries.forEach { encoding ->
            listOf(0, 15, 2581, 3900, 59536).forEach { raw -> assertEquals(raw, encoding.toRaw(encoding.fromRaw(raw))) }
        }
        assertEquals(60.0, Encoding.NEGATIVE_TEN_MILLIAMPS.fromRaw(0xE890), 0.0)
        assertEquals(-15.0, Encoding.DECIKELVIN.fromRaw(2581), 0.0)
    }

    @Test
    fun `values that don't fit a register are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { Encoding.MILLIVOLTS.toRaw(70.0) }
        assertThrows(IllegalArgumentException::class.java) { Encoding.TEN_MILLIVOLTS.toRaw(-1.0) }
    }

    @Test
    fun `every 60V preset covers every item on its settings card`() {
        val card = setOf(
            CELL_HIGH, CELL_HIGH_RECOVER, CELL_LOW, CELL_LOW_RECOVER,
            PACK_HIGH, PACK_HIGH_RECOVER, PACK_LOW, PACK_LOW_RECOVER,
            HARDWARE_CELL_HIGH, HARDWARE_CELL_LOW,
            PACK_HIGH_DELAY, PACK_LOW_DELAY, CELL_HIGH_DELAY, CELL_LOW_DELAY,
            CHARGE_OVER_CURRENT, CHARGE_OVER_CURRENT_DELAY, CHARGE_OVER_CURRENT_RELEASE,
            DISCHARGE_OVER_CURRENT, DISCHARGE_OVER_CURRENT_DELAY, DISCHARGE_OVER_CURRENT_RELEASE,
            CHARGE_HIGH_TEMP, CHARGE_HIGH_TEMP_RECOVER, CHARGE_LOW_TEMP, CHARGE_LOW_TEMP_RECOVER,
            DISCHARGE_HIGH_TEMP, DISCHARGE_HIGH_TEMP_RECOVER, DISCHARGE_LOW_TEMP, DISCHARGE_LOW_TEMP_RECOVER,
            CHARGE_HIGH_TEMP_DELAY, CHARGE_LOW_TEMP_DELAY, DISCHARGE_HIGH_TEMP_DELAY, DISCHARGE_LOW_TEMP_DELAY,
            BALANCE_VOLTAGE, BALANCE_ACCURACY, FULL_VOLTAGE, EMPTY_VOLTAGE,
            SOC_100, SOC_90, SOC_80, SOC_70, SOC_60, SOC_50, SOC_40, SOC_30, SOC_20, SOC_10,
        )
        Presets.all.forEach {
            assertEquals(it.name, card, it.values.keys)
            // The card's MOS high temperature has no setting on the SP17S005 (owner, 2026-10-28) and is
            // fixed by the board on the DB20SA02 (its card).
            assertEquals(emptyList<String>(), it.setByHand)
        }
    }

    @Test
    fun `DB20SA02 27-41Ah preset encodes to its card's values`() {
        val raw = Presets.DB20SA02_60V_27_41AH.values.mapValues { (setting, value) -> setting.encoding.toRaw(value) }
        val expected = mapOf(
            CELL_HIGH to 4200, CELL_HIGH_RECOVER to 4150, CELL_LOW to 2700, CELL_LOW_RECOVER to 2900,
            PACK_HIGH to 6700, PACK_HIGH_RECOVER to 6640, PACK_LOW to 4320, PACK_LOW_RECOVER to 4640,
            HARDWARE_CELL_HIGH to 4250, HARDWARE_CELL_LOW to 2500,
            PACK_HIGH_DELAY to 2, PACK_LOW_DELAY to 2, CELL_HIGH_DELAY to 2, CELL_LOW_DELAY to 2,
            CHARGE_OVER_CURRENT to 2000, CHARGE_OVER_CURRENT_DELAY to 10, CHARGE_OVER_CURRENT_RELEASE to 32,
            DISCHARGE_OVER_CURRENT to 0xE890, DISCHARGE_OVER_CURRENT_DELAY to 30, DISCHARGE_OVER_CURRENT_RELEASE to 32,
            CHARGE_HIGH_TEMP to 3231, CHARGE_HIGH_TEMP_RECOVER to 3181, CHARGE_LOW_TEMP to 2761, CHARGE_LOW_TEMP_RECOVER to 2811,
            DISCHARGE_HIGH_TEMP to 3331, DISCHARGE_HIGH_TEMP_RECOVER to 3231, DISCHARGE_LOW_TEMP to 2581, DISCHARGE_LOW_TEMP_RECOVER to 2631,
            CHARGE_HIGH_TEMP_DELAY to 5, CHARGE_LOW_TEMP_DELAY to 5, DISCHARGE_HIGH_TEMP_DELAY to 5, DISCHARGE_LOW_TEMP_DELAY to 5,
            BALANCE_VOLTAGE to 3900, BALANCE_ACCURACY to 15, FULL_VOLTAGE to 4130, EMPTY_VOLTAGE to 2800,
            SOC_100 to 4140, SOC_90 to 4060, SOC_80 to 3990, SOC_70 to 3920, SOC_60 to 3840,
            SOC_50 to 3770, SOC_40 to 3690, SOC_30 to 3600, SOC_20 to 3460, SOC_10 to 3310,
        )
        assertEquals(expected, raw)
    }

    @Test
    fun `DB20SA02 23Ah preset encodes to its card's values`() {
        val raw = Presets.DB20SA02_60V_23AH.values.mapValues { (setting, value) -> setting.encoding.toRaw(value) }
        val from27to41 = Presets.DB20SA02_60V_27_41AH.values.mapValues { (setting, value) -> setting.encoding.toRaw(value) }
        val expected = from27to41 + mapOf(
            CELL_HIGH to 4180, CELL_HIGH_RECOVER to 4100, PACK_HIGH to 6680, PACK_HIGH_RECOVER to 6560, FULL_VOLTAGE to 4080,
            SOC_100 to 4090, SOC_90 to 4030, SOC_80 to 3960, SOC_70 to 3890, SOC_60 to 3820,
            SOC_50 to 3750, SOC_40 to 3680, SOC_30 to 3580, SOC_20 to 3450, SOC_10 to 3300,
        )
        assertEquals(expected, raw)
        // Balance from 3.90 V on both DB20SA02 presets, unlike the SP17S005 card.
        assertEquals(3900, raw[BALANCE_VOLTAGE])
    }

    @Test
    fun `DB20SA02 presets differ from the SP17S005 ones only where the cards do`() {
        listOf(Presets.V60_23AH to Presets.DB20SA02_60V_23AH, Presets.V60_27_41AH to Presets.DB20SA02_60V_27_41AH).forEach { (sp, db) ->
            val different = sp.values.keys.filter { sp.values[it] != db.values[it] }.toSet()
            assertEquals(db.name, setOf(CHARGE_HIGH_TEMP, CHARGE_HIGH_TEMP_RECOVER, BALANCE_VOLTAGE), different)
            assertEquals(sp.values.keys, db.values.keys)
            assertEquals(BmsModels.DB20SA02, db.model)
        }
    }

    @Test
    fun `27-41Ah preset encodes to the card's values`() {
        val raw = Presets.V60_27_41AH.values.mapValues { (setting, value) -> setting.encoding.toRaw(value) }
        val expected = mapOf(
            CELL_HIGH to 4200, CELL_HIGH_RECOVER to 4150, CELL_LOW to 2700, CELL_LOW_RECOVER to 2900,
            PACK_HIGH to 6700, PACK_HIGH_RECOVER to 6640, PACK_LOW to 4320, PACK_LOW_RECOVER to 4640,
            HARDWARE_CELL_HIGH to 4250, HARDWARE_CELL_LOW to 2500,
            PACK_HIGH_DELAY to 2, PACK_LOW_DELAY to 2, CELL_HIGH_DELAY to 2, CELL_LOW_DELAY to 2,
            CHARGE_OVER_CURRENT to 2000, CHARGE_OVER_CURRENT_DELAY to 10, CHARGE_OVER_CURRENT_RELEASE to 32,
            DISCHARGE_OVER_CURRENT to 0xE890, DISCHARGE_OVER_CURRENT_DELAY to 30, DISCHARGE_OVER_CURRENT_RELEASE to 32,
            CHARGE_HIGH_TEMP to 3271, CHARGE_HIGH_TEMP_RECOVER to 3211, CHARGE_LOW_TEMP to 2761, CHARGE_LOW_TEMP_RECOVER to 2811,
            DISCHARGE_HIGH_TEMP to 3331, DISCHARGE_HIGH_TEMP_RECOVER to 3231, DISCHARGE_LOW_TEMP to 2581, DISCHARGE_LOW_TEMP_RECOVER to 2631,
            CHARGE_HIGH_TEMP_DELAY to 5, CHARGE_LOW_TEMP_DELAY to 5, DISCHARGE_HIGH_TEMP_DELAY to 5, DISCHARGE_LOW_TEMP_DELAY to 5,
            BALANCE_VOLTAGE to 4140, BALANCE_ACCURACY to 15, FULL_VOLTAGE to 4130, EMPTY_VOLTAGE to 2800,
            SOC_100 to 4140, SOC_90 to 4060, SOC_80 to 3990, SOC_70 to 3920, SOC_60 to 3840,
            SOC_50 to 3770, SOC_40 to 3690, SOC_30 to 3600, SOC_20 to 3460, SOC_10 to 3310,
        )
        assertEquals(expected, raw)
    }

    @Test
    fun `23Ah preset differs only where the card says`() {
        val a = Presets.V60_23AH.values
        val b = Presets.V60_27_41AH.values
        val different = a.keys.filter { a[it] != b[it] }.toSet()
        assertEquals(
            setOf(CELL_HIGH, CELL_HIGH_RECOVER, PACK_HIGH, PACK_HIGH_RECOVER, BALANCE_VOLTAGE, FULL_VOLTAGE) +
                setOf(SOC_100, SOC_90, SOC_80, SOC_70, SOC_60, SOC_50, SOC_40, SOC_30, SOC_20, SOC_10),
            different,
        )
        assertEquals(4.18, a[CELL_HIGH]!!, 0.0)
        assertEquals(4.10, a[CELL_HIGH_RECOVER]!!, 0.0)
        assertEquals(66.8, a[PACK_HIGH]!!, 0.0)
        assertEquals(65.6, a[PACK_HIGH_RECOVER]!!, 0.0)
        assertEquals(4.09, a[BALANCE_VOLTAGE]!!, 0.0)
        assertEquals(4.08, a[FULL_VOLTAGE]!!, 0.0)
        assertEquals(listOf(4.09, 4.03, 3.96, 3.89, 3.82, 3.75, 3.68, 3.58, 3.45, 3.30),
            listOf(SOC_100, SOC_90, SOC_80, SOC_70, SOC_60, SOC_50, SOC_40, SOC_30, SOC_20, SOC_10).map { a[it]!! })
    }

    @Test
    fun `pack models pick the right preset and expected capacity`() {
        assertEquals(Presets.V60_23AH, PackModel.V60_23AH.preset)
        listOf(PackModel.V60_27AH, PackModel.V60_32AH, PackModel.V60_36AH, PackModel.V60_41AH)
            .forEach { assertEquals(Presets.V60_27_41AH, it.preset) }
        assertEquals(28.0..29.0, PackModel.V60_32AH.expectedAh)
        assertEquals(Presets.DB20SA02_60V_23AH, PackModel.DB20SA02_60V_23AH.preset)
        listOf(PackModel.DB20SA02_60V_27AH, PackModel.DB20SA02_60V_32AH, PackModel.DB20SA02_60V_36AH, PackModel.DB20SA02_60V_41AH)
            .forEach { assertEquals(Presets.DB20SA02_60V_27_41AH, it.preset) }
        assertTrue(boardModels(BmsModels.SP17S005).all { it.preset.cardRevision == "60V NMC card Rev 4.0" })
        assertTrue(boardModels(BmsModels.DB20SA02).all { it.preset.cardRevision == "60V NMC DB20SA02 card Rev 4.0" })
    }

    @Test
    fun `both boards offer the same five pack models with the same capacities`() {
        val sp = boardModels(BmsModels.SP17S005)
        val db = boardModels(BmsModels.DB20SA02)
        assertEquals(sp.map { it.label }, db.map { it.label })
        assertEquals(sp.map { it.expectedAh }, db.map { it.expectedAh })
        assertEquals(PackModel.entries.toSet(), (sp + db).toSet())
    }

    @Test
    fun `accepted capacity is the card's range plus and minus 4 Ah`() {
        assertEquals(14.9..23.7, PackModel.V60_23AH.acceptedAh)
        assertEquals(19.9..28.9, PackModel.V60_27AH.acceptedAh)
        assertEquals(24.0..33.0, PackModel.V60_32AH.acceptedAh)
        assertEquals(28.0..37.2, PackModel.V60_36AH.acceptedAh)
        assertEquals(32.0..41.4, PackModel.V60_41AH.acceptedAh)
        listOf(BmsModels.SP17S005, BmsModels.DB20SA02).forEach { board ->
            assertEquals(listOf("23Ah", "27Ah", "32Ah", "36Ah", "41Ah"), boardModels(board).map { it.size })
        }
        assertEquals(boardModels(BmsModels.SP17S005).map { it.acceptedAh }, boardModels(BmsModels.DB20SA02).map { it.acceptedAh })
    }

    @Test
    fun `the SP17S005 is recognised only with its board string and the new protocol`() {
        assertEquals(BmsModels.SP17S005, BmsModels.identify("SP17S005P17S50A", 1))
        assertEquals(null, BmsModels.identify("SP17S005P17S50A", 0))
        assertEquals(null, BmsModels.identify("SP17S005P17S50A", null))
        assertEquals(null, BmsModels.identify("DB24SA08", 1))
    }

    @Test
    fun `the DB20SA02 is recognised by its board string and the new protocol`() {
        // The board string a new DB20SA02 reports (2026-12-20 log); confirmed on a real pack.
        assertEquals(true, BmsModels.DB20SA02.confirmedOnHardware)
        assertEquals(BmsModels.DB20SA02, BmsModels.identify("DB20SA02L2050A", 1))
        assertEquals(null, BmsModels.identify("DB20SA02L2050A", 0))
        assertEquals(null, BmsModels.identify("DB20SA02L2050A", null))
    }

    @Test
    fun `a board not yet confirmed on hardware is only recognised in debug builds`() {
        val unconfirmed = listOf(BmsModels.DB20SA02.copy(confirmedOnHardware = false))
        assertEquals(null, BmsModels.identify("DB20SA02L2050A", 1, profiles = unconfirmed))
        assertEquals(unconfirmed.single(), BmsModels.identify("DB20SA02L2050A", 1, allowUnconfirmed = true, profiles = unconfirmed))
    }

    @Test
    fun `a real DB20SA02's board-string reply checks out and identifies it`() {
        // The 0x05 reply from a new board (2026-12-20 log): DD 05 00 0E <14 bytes> FC C0 77.
        val frame = "DD 05 00 0E 44 42 32 30 53 41 30 32 4C 32 30 35 30 41 FC C0 77".split(' ').map { it.toInt(16).toByte() }.toByteArray()
        assertEquals(0xFCC0, JbdFrame.checksum(frame, from = 2, until = 18))
        val name = JbdParser.hardwareName(frame.copyOfRange(4, 18))
        assertEquals("DB20SA02L2050A", name)
        assertEquals(BmsModels.DB20SA02, BmsModels.identify(name, 1))
    }

    @Test
    fun `function bits - the SP17S005 changes only the balance bits, the DB20SA02 also clears Switch and sets RTC`() {
        val sp = BmsModels.SP17S005
        assertEquals(0x000E, sp.applyFunctionBits(0x0006))
        assertEquals(0x004D, sp.applyFunctionBits(0x0041)) // keeps Switch and RTC as they were
        val db = BmsModels.DB20SA02
        assertEquals(0x004E, db.applyFunctionBits(0x0007))
        assertEquals(0x004E, db.applyFunctionBits(0x0006))
        assertEquals(0x00EE, db.applyFunctionBits(0x00A3)) // keeps LED count (bit 5) and FCC (bit 7)
    }

    @Test
    fun `a profile can't change function bits beyond balance, charge balance, Switch and RTC`() {
        val sp = BmsModels.SP17S005
        assertThrows(IllegalArgumentException::class.java) { sp.copy(functionBitsOn = sp.functionBitsOn or 0x02) } // load detect
        assertThrows(IllegalArgumentException::class.java) { sp.copy(functionBitsOff = 0x80) } // FCC
        assertThrows(IllegalArgumentException::class.java) { sp.copy(functionBitsOff = JbdSetting.RTC, functionBitsOn = sp.functionBitsOn or JbdSetting.RTC) }
        assertThrows(IllegalArgumentException::class.java) { sp.copy(functionBitsOn = JbdSetting.BALANCE_ON) } // static balance
    }

    private fun boardModels(board: BmsModelProfile) = PackModel.entries.filter { it.preset.model == board }
}
