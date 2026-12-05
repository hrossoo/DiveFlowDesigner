package com.rosso.formationlab.app

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosso.formationlab.engine.DivePool
import com.rosso.formationlab.engine.History
import com.rosso.formationlab.engine.Jump
import com.rosso.formationlab.engine.JumpFile
import com.rosso.formationlab.engine.Ops
import com.rosso.formationlab.engine.Point
import com.rosso.formationlab.engine.Vec
import java.io.File
import java.util.UUID

/** Jumps and custom pools, kept as files in the app's private storage. */
class Store(private val ctx: Context) {
    private val dir = File(ctx.filesDir, "jumps").apply { mkdirs() }
    private val poolDir = File(ctx.filesDir, "pools").apply { mkdirs() }

    data class Entry(val id: String, val jump: Jump, val modified: Long)

    private fun file(id: String) = File(dir, "$id.${JumpFile.EXTENSION}")

    fun list(): List<Entry> = dir.listFiles { f -> f.extension == JumpFile.EXTENSION }.orEmpty()
        .mapNotNull { f -> runCatching { Entry(f.nameWithoutExtension, JumpFile.decode(f.readText()), f.lastModified()) }.getOrNull() }
        .sortedByDescending { it.modified }

    fun load(id: String): Jump = JumpFile.decode(file(id).readText())
    fun save(id: String, jump: Jump) = file(id).writeText(JumpFile.encode(jump))
    fun delete(id: String) { file(id).delete() }
    fun create(jump: Jump): String = UUID.randomUUID().toString().also { save(it, jump) }

    /** Reads a shared jump file. Throws if it is not one of ours. */
    fun import(uri: Uri): String {
        val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: error("Could not read the file")
        return create(JumpFile.decode(text))
    }

    fun pools(): List<DivePool> = poolDir.listFiles().orEmpty().sortedBy { it.name }
        .mapNotNull { f -> runCatching { JumpFile.decodePool(f.readText()) }.getOrNull() }

    fun savePool(pool: DivePool) {
        File(poolDir, pool.name.replace(Regex("[^A-Za-z0-9 _-]"), "_") + ".json").writeText(JumpFile.encodePool(pool))
    }
}

/** The jump being edited: undo history, which point is showing, and what is selected. */
class EditorState(private val store: Store, val id: String, initial: Jump) {
    private val history = History(initial)
    var jump by mutableStateOf(initial); private set
    var pointIndex by mutableIntStateOf(0)
    var selection by mutableStateOf(setOf<Int>())
    var dragDelta by mutableStateOf(Vec.ZERO)
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set

    val point: Point get() = jump.points[pointIndex.coerceIn(0, jump.points.size - 1)]

    /** The current point, with the selection shifted by a drag that has not been dropped yet. */
    fun shown(): Point = if (dragDelta == Vec.ZERO) point else Ops.move(jump, pointIndex, selection, dragDelta).points[pointIndex]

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
