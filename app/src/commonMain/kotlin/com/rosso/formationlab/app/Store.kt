package com.rosso.formationlab.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosso.formationlab.engine.Body
import com.rosso.formationlab.engine.DesignerFile
import com.rosso.formationlab.engine.DivePool
import com.rosso.formationlab.engine.Grips
import com.rosso.formationlab.engine.History
import com.rosso.formationlab.engine.Jump
import com.rosso.formationlab.engine.JumpFile
import com.rosso.formationlab.engine.Ops
import com.rosso.formationlab.engine.Point
import com.rosso.formationlab.engine.Vec
import kotlin.random.Random

/** Jumps, custom pools and view settings, kept on the device (or in the browser). */
class Store(private val storage: Storage) {
    data class Entry(val id: String, val jump: Jump)

    private fun key(id: String) = "jumps/$id"

    /** Jump ids, most recently changed first. */
    private fun order(): List<String> = storage.read("order")?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()

    private fun touch(id: String) {
        val now = order()
        if (now.firstOrNull() != id) storage.write("order", (listOf(id) + now.filter { it != id }).joinToString("\n"))
    }

    fun list(): List<Entry> {
        val ids = storage.keys("jumps/").map { it.removePrefix("jumps/") }
        val known = order().filter { it in ids }
        return (known + ids.filter { it !in known }).mapNotNull { id ->
            runCatching { Entry(id, JumpFile.decode(storage.read(key(id))!!)) }.getOrNull()
        }
    }

    fun load(id: String): Jump = JumpFile.decode(storage.read(key(id)) ?: error("That jump no longer exists"))
    fun save(id: String, jump: Jump) { storage.write(key(id), JumpFile.encode(jump)); touch(id) }
    fun delete(id: String) = storage.delete(key(id))

    fun create(jump: Jump): String {
        val id = (1..16).map { "0123456789abcdef"[Random.nextInt(16)] }.joinToString("")
        save(id, jump)
        return id
    }

    /**
     * Adds a jump from the text of a file: one of our own jump files, or a Skydive Designer ".jump"
     * file. Returns the new jump's id and any notes about things that could not be carried over.
     * Throws if the text is neither.
     */
    fun import(text: String): Pair<String, List<String>> =
        if (DesignerFile.looksLike(text)) DesignerFile.decode(text).let { create(it.jump) to it.notes } else create(JumpFile.decode(text)) to emptyList()

    fun pools(): List<DivePool> = storage.keys("pools/").sorted()
        .mapNotNull { k -> runCatching { JumpFile.decodePool(storage.read(k)!!) }.getOrNull() }

    fun savePool(pool: DivePool) =
        storage.write("pools/" + pool.name.replace(Regex("[^A-Za-z0-9 _-]"), "_"), JumpFile.encodePool(pool))

    private fun readFlag(name: String, default: Boolean) = storage.read("prefs/$name")?.let { it == "on" } ?: default
    private fun writeFlag(name: String, on: Boolean) = storage.write("prefs/$name", if (on) "on" else "off")

    var backdrop: Boolean
        get() = readFlag("backdrop", default = true)
        set(on) = writeFlag("backdrop", on)

    /** Dragged jumpers land on the quarter-metre grid. */
    var snapGrid: Boolean
        get() = readFlag("snapGrid", default = false)
        set(on) = writeFlag("snapGrid", on)

    /** After a jumper is moved or turned, hands take the grips in reach and let go of the ones out of reach. */
    var autoGrip: Boolean
        get() = readFlag("autoGrip", default = true)
        set(on) = writeFlag("autoGrip", on)

    /** Dragged jumpers jump onto a grip when a hand comes close to one. */
    var snapGrip: Boolean
        get() = readFlag("snapGrip", default = true)
        set(on) = writeFlag("snapGrip", on)
}

/** The jump being edited: undo history, which point is showing, and what is selected. */
class EditorState(private val store: Store, val id: String, initial: Jump) {
    private val history = History(initial)
    var jump by mutableStateOf(initial); private set
    var pointIndex by mutableIntStateOf(0)
    var selection by mutableStateOf(setOf<Int>())
    var dragDelta by mutableStateOf(Vec.ZERO)
    /** The jumper under the finger during a drag: the one that lands on the grid. */
    var dragAnchor by mutableStateOf<Int?>(null)
    var snapGrid by mutableStateOf(store.snapGrid); private set
    var snapGrip by mutableStateOf(store.snapGrip); private set

    fun toggleSnapGrid() { snapGrid = !snapGrid; store.snapGrid = snapGrid }
    fun toggleSnapGrip() { snapGrip = !snapGrip; store.snapGrip = snapGrip }
    var autoGrip by mutableStateOf(store.autoGrip); private set
    fun toggleAutoGrip() { autoGrip = !autoGrip; store.autoGrip = autoGrip }

    /** How far the selection is being turned by a gesture that has not been released yet, in degrees. */
    var rotDelta by mutableStateOf(0.0)
    /** A hand being dragged: whose, which one, and where the finger is. */
    var handDrag by mutableStateOf<Triple<Int, Boolean, Vec>?>(null)

    /** [after], with the grips of the moved jumpers tidied if that is switched on. */
    private fun settled(after: Jump): Jump =
        if (!autoGrip) after else after.copy(points = after.points.mapIndexed { i, p -> if (i == pointIndex) Grips.settle(after, point, p, selection) else p })

    /** Where the turn handle sits for the current selection in [shown], or null if there is none. */
    fun rotateHandle(shown: Point): Vec? {
        if (side || shown.plane) return null
        val poses = shown.poses.filter { it.slotId in selection }
        if (poses.isEmpty()) return null
        if (poses.size == 1) return Body.pos(poses[0]) + Body.fwd(poses[0]) * (if (jump.stanceOf(poses[0]).vertical) 0.75 else 1.08)
        val c = Ops.centroid(shown, selection)
        return c + Vec(0.0, -(poses.maxOf { (Body.pos(it) - c).len() } + 1.1)).rotate(rotDelta)
    }

    /** The hands that can be dragged: those of a single selected jumper with arms. Left first. */
    fun handHandles(shown: Point): List<Pair<Boolean, Vec>> {
        if (side || shown.plane || selection.size != 1) return emptyList()
        val p = shown.pose(selection.first()) ?: return emptyList()
        val s = jump.stanceOf(p)
        return if (Body.hasArms(s)) listOf(true to Body.hand(p, s, true), false to Body.hand(p, s, false)) else emptyList()
    }

    /** Applies the turn in progress. */
    fun dropRotate(snapHeadings: Boolean) {
        if (rotDelta == 0.0) return
        var next = Ops.rotate(jump, pointIndex, selection, rotDelta)
        if (snapHeadings && selection.size == 1) next = Ops.snapHeadings(next, pointIndex, selection)
        rotDelta = 0.0
        apply(settled(next))
    }

    /** Applies the hand being dragged: it lands on a grip if it was dropped close to one. */
    fun dropHand() {
        val (id, left, at) = handDrag ?: return
        handDrag = null
        apply(Ops.reachHand(jump, pointIndex, id, left, at, snap = true))
    }

    /** The drag as it will be applied, after grid and grip snapping. */
    fun dragOffset(): Vec =
        Ops.snapDrag(jump, pointIndex, selection, dragAnchor, dragDelta, if (snapGrid) Body.GRID else null, snapGrip)
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set

    val point: Point get() = jump.points[pointIndex.coerceIn(0, jump.points.size - 1)]

    /** Looking from the side: jumpers show full length at their own level, and dragging changes the level. */
    var side by mutableStateOf(initial.flying.horizontal && initial.points.any { pt -> pt.poses.any { it.z != 0.0 } })

    /** The current point as it is on screen: from above, or from the side. Taps and lassos are tested against this. */
    fun onScreen(): Point = if (side) Ops.sideView(jump, point) else point

    /** The current point, with the selection shifted by a drag that has not been dropped yet. */
    fun shown(): Point = when {
        side -> Ops.sideView(jump, if (dragDelta == Vec.ZERO) point else Ops.moveSide(jump, pointIndex, selection, dragDelta).points[pointIndex])
        else -> {
            var j = jump
            if (dragDelta != Vec.ZERO) j = settled(Ops.move(j, pointIndex, selection, dragOffset()))
            if (rotDelta != 0.0) j = settled(Ops.rotate(j, pointIndex, selection, rotDelta))
            handDrag?.let { (id, left, at) -> j = Ops.reachHand(j, pointIndex, id, left, at, snap = true) }
            j.points[pointIndex]
        }
    }

    /** Applies the drag in progress. */
    fun drop() {
        val next = if (side) Ops.moveSide(jump, pointIndex, selection, dragDelta) else settled(Ops.move(jump, pointIndex, selection, dragOffset()))
        dragDelta = Vec.ZERO
        apply(next)
    }

    fun apply(next: Jump) { history.push(next); sync() }
    fun undo() { history.undo(); sync() }
    fun redo() { history.redo(); sync() }

    private fun sync() {
        jump = history.current
        pointIndex = pointIndex.coerceIn(0, jump.points.size - 1)
        val ids = jump.slots.map { it.id }.toSet()
        selection = selection.filter { it in ids }.toSet()
        canUndo = history.canUndo
        canRedo = history.canRedo
        store.save(id, jump)
    }
}
