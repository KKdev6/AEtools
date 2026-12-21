package com.anantenergies.bms.factory.flow

import com.anantenergies.bms.ble.GattLink
import com.anantenergies.bms.ble.GattLinkFactory
import com.anantenergies.bms.dev.TrafficLog
import com.anantenergies.bms.drivers.jbd.JbdBrand
import com.anantenergies.bms.factory.apply.ApplyResult
import com.anantenergies.bms.factory.apply.BoardIdentity
import com.anantenergies.bms.factory.apply.PresetApplier
import com.anantenergies.bms.factory.apply.WritePlan
import com.anantenergies.bms.factory.checklist.AutoCheck
import com.anantenergies.bms.factory.checklist.Checklist
import com.anantenergies.bms.factory.checklist.LiveReading
import com.anantenergies.bms.factory.model.BmsModelProfile
import com.anantenergies.bms.factory.model.JbdSetting
import com.anantenergies.bms.factory.model.PackModel
import com.anantenergies.bms.factory.protocol.GattBoardChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The board being worked on. */
data class Board(val name: String, val address: String)

/** Where one pack is in the apply flow (CLAUDE.md, Factory app, Apply flow). */
sealed interface Step {
    data object ChooseBoard : Step

    data class Connecting(val board: Board) : Step

    /** Couldn't connect, or lost the link outside an apply. */
    data class ConnectFailed(val board: Board, val message: String) : Step

    /** A board the app doesn't know: nothing is written. */
    data class UnknownBoard(val board: Board, val identity: BoardIdentity) : Step

    /** Choosing the pack model. [previous] is the one chosen before, when coming back from the review. */
    data class EnterDetails(val board: Board, val profile: BmsModelProfile, val boardName: String, val previous: PackModel? = null) : Step

    data class Reading(val board: Board) : Step

    /**
     * The BMS is set to a cell count the presets aren't for ([cells] is null if it didn't say).
     * Found before the review, so nothing was written; the link is closed so staff can fix it in the JBD app.
     */
    data class WrongCellCount(val board: Board, val profile: BmsModelProfile, val cells: Int?) : Step

    data class Review(val board: Board, val plan: WritePlan) : Step

    data class Applying(val board: Board, val plan: WritePlan, val done: Int, val total: Int) : Step

    /** Stopped, or written but the read-back found a problem: why, and what to do. */
    data class Applied(val board: Board, val plan: WritePlan, val result: ApplyResult) : Step

    /** Written and read back correctly, with the automatic checks on a live reading. Nothing is stored. */
    data class Done(
        val board: Board,
        val plan: WritePlan,
        val verified: ApplyResult.Applied,
        val live: LiveReading?,
        val checks: List<AutoCheck>,
    ) : Step
}

/**
 * Drives one pack through connect → identify → pack model → review → apply and read back → checks.
 * Each action is a suspend function; the screen calls one at a time and shows [step].
 */
class FactorySession(
    private val scope: CoroutineScope,
    private val links: GattLinkFactory,
    private val log: TrafficLog?,
    /** Debug builds only: also write to BMS models not yet confirmed on hardware. */
    private val allowUnconfirmedBoards: Boolean = false,
) {
    private val _step = MutableStateFlow<Step>(Step.ChooseBoard)
    val step: StateFlow<Step> = _step.asStateFlow()

    private var link: GattLink? = null
    private var channel: GattBoardChannel? = null
    private var applier: PresetApplier? = null
    private var boardName = ""

    suspend fun connect(board: Board) {
        _step.value = Step.Connecting(board)
        val identity = open(board.address)
        _step.value = when {
            identity == null -> Step.ConnectFailed(board, "Couldn't connect. Wake the BMS (connect a load or charger) and try again.")
            identity.profile == null -> {
                close()
                Step.UnknownBoard(board, identity)
            }
            else -> {
                boardName = identity.boardName.orEmpty()
                Step.EnterDetails(board, identity.profile, boardName)
            }
        }
    }

    /** Reads every current value (the backup) and builds the plan for [pack]. */
    suspend fun review(pack: PackModel) {
        val current = _step.value as? Step.EnterDetails ?: return
        _step.value = Step.Reading(current.board)
        val backup = applier?.readAll(current.profile)
        if (backup == null) {
            close()
            _step.value = Step.ConnectFailed(current.board, "Couldn't read the BMS settings. Nothing was written. Tap Log to see which read failed.")
            return
        }
        // Found 2026-11-05: a board set to 11 cells got the 16S preset written. Stop before anything is written.
        val cells = backup[JbdSetting.CELL_COUNT]
        if (cells != current.profile.cellCount) {
            log?.info("Cell count is $cells, presets are for ${current.profile.cellCount}: nothing written")
            close()
            _step.value = Step.WrongCellCount(current.board, current.profile, cells)
            return
        }
        val plan = WritePlan.create(current.profile, pack, backup)
        log?.info("Plan: ${pack.label}, ${plan.writes.count { it.changes }} of ${plan.writes.size} settings change")
        _step.value = Step.Review(current.board, plan)
    }

    /** Back from the review to the pack model, keeping the connection. */
    fun editDetails() {
        val current = _step.value as? Step.Review ?: return
        _step.value = Step.EnterDetails(current.board, current.plan.profile, boardName, previous = current.plan.pack)
    }

    /** Writes the plan; when everything reads back correctly, runs the checks and shows Done. */
    suspend fun apply() {
        val current = _step.value as? Step.Review ?: return
        val applier = applier ?: return
        val result = applier.apply(current.plan) { done, total ->
            _step.value = Step.Applying(current.board, current.plan, done, total)
        }
        log?.info("Apply result: $result")
        _step.value = finished(current.board, current.plan, result)
    }

    /** After an unconfirmed save: reads everything back on the same connection to see what saved. */
    suspend fun readBack() {
        val current = _step.value as? Step.Applied ?: return
        val result = applier?.verify(current.plan) ?: return
        _step.value = finished(current.board, current.plan, result)
    }

    /** Reads the live values again, e.g. after a sensor was fixed. */
    suspend fun refreshChecks() {
        val current = _step.value as? Step.Done ?: return
        _step.value = done(current.board, current.plan, current.verified)
    }

    private suspend fun finished(board: Board, plan: WritePlan, result: ApplyResult): Step =
        if (result is ApplyResult.Applied && result.passed) done(board, plan, result) else Step.Applied(board, plan, result)

    private suspend fun done(board: Board, plan: WritePlan, verified: ApplyResult.Applied): Step.Done {
        val live = applier?.readLive()
        return Step.Done(board, plan, verified, live, Checklist.automatic(plan.profile, live))
    }

    /** Starts again from a fresh read of the same board, e.g. after a failed apply. */
    suspend fun retry() {
        val board = when (val current = _step.value) {
            is Step.Applied -> current.board
            is Step.ConnectFailed -> current.board
            is Step.WrongCellCount -> current.board
            else -> return
        }
        close()
        connect(board)
    }

    /** Disconnects and goes back to the board list. */
    fun reset() {
        close()
        _step.value = Step.ChooseBoard
    }

    private suspend fun open(address: String): BoardIdentity? {
        close()
        val link = links.create(address, JbdBrand.PROFILE)
        try {
            link.connect()
            val channel = GattBoardChannel(link, scope, log)
            val applier = PresetApplier(channel, allowUnconfirmedBoards)
            val identity = applier.identify()
            log?.info("Board: ${identity.boardName}, chip type ${identity.chipType}, profile ${identity.profile?.id}")
            this.link = link
            this.channel = channel
            this.applier = applier
            if (identity.boardName != null) return identity
            close()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            log?.error("Connect failed: ${e.message}")
            link.close()
        }
        return null
    }

    private fun close() {
        channel?.close()
        link?.close()
        channel = null
        link = null
        applier = null
    }
}
