package com.rosso.formationlab.engine

import kotlinx.serialization.Serializable
import kotlin.random.Random

/**
 * One entry of a dive pool. A random is one formation (1 point); a block is two formations with a
 * set move between them (2 points). [pictures] optionally holds the layouts, one list per formation.
 */
@Serializable
data class PoolItem(
    val code: String,
    val name: String,
    val second: String? = null,
    val pictures: List<List<Pose>> = emptyList(),
) {
    val isBlock get() = second != null
    val points get() = if (isBlock) 2 else 1
}

@Serializable
data class DivePool(val name: String, val jumpers: Int, val items: List<PoolItem>, val minPoints: Int = 5)

object Pools {
    private fun r(code: String, name: String) = PoolItem(code, name)
    private fun b(code: Int, first: String, second: String) = PoolItem(code.toString(), first, second)

    /**
     * Names of the 4-way formation skydiving pool (16 randoms, 22 blocks). Names only: the layouts
     * are not included, so drawn points start as a plain star for you to arrange.
     */
    val FS4 = DivePool(
        "4-way FS (names only)", 4,
        listOf(
            r("A", "Unipod"), r("B", "Stairstep Diamond"), r("C", "Murphy Flake"), r("D", "Yuan"),
            r("E", "Meeker"), r("F", "Open Accordian"), r("G", "Cataccord"), r("H", "Bow"),
            r("J", "Donut"), r("K", "Hook"), r("L", "Adder"), r("M", "Star"),
            r("N", "Crank"), r("O", "Satellite"), r("P", "Sidebody"), r("Q", "Phalanx"),
            b(1, "Snowflake", "Snowflake"), b(2, "Sidebody Donut", "Side Flake Donut"),
            b(3, "Side Flake Opal", "Turf"), b(4, "Monopod", "Monopod"), b(5, "Opal", "Opal"),
            b(6, "Stardian", "Stardian"), b(7, "Sidebuddies", "Sidebuddies"),
            b(8, "Canadian Tee", "Canadian Tee"), b(9, "Cat + Accordian", "Cat + Accordian"),
            b(10, "Diamond", "Bunyip"), b(11, "Photon", "Photon"), b(12, "Bundy", "Bundy"),
            b(13, "Mixed Accordian", "Mixed Accordian"), b(14, "Bipole", "Bipole"),
            b(15, "Caterpillar", "Caterpillar"), b(16, "Compressed Accordian", "Box"),
            b(17, "Danish Tee", "Murphy"), b(18, "Zircon", "Zircon"), b(19, "Ritz", "Icepick"),
            b(20, "Piver", "Viper"), b(21, "Zig Zag", "Marquis"), b(22, "Tee", "Chinese Tee"),
        ),
    )

    /**
     * Draws rounds the way a competition draw works: items come out of the pool without being
     * reused until the pool runs dry, and each round stops once it has at least [DivePool.minPoints].
     */
    fun draw(pool: DivePool, rounds: Int, rng: Random = Random.Default): List<List<PoolItem>> {
        if (pool.items.isEmpty()) return emptyList()
        var bag = pool.items.shuffled(rng).toMutableList()
        return (1..rounds).map {
            val round = ArrayList<PoolItem>()
            while (round.sumOf { it.points } < pool.minPoints) {
                if (bag.isEmpty()) bag = pool.items.filter { it !in round }.ifEmpty { pool.items }.shuffled(rng).toMutableList()
                round += bag.removeAt(0)
            }
            round
        }
    }

    fun describe(round: List<PoolItem>): String = round.joinToString(" - ") { it.code }

    /** Turns a drawn round into a jump with one point per formation. */
    fun build(pool: DivePool, round: List<PoolItem>, name: String): Jump {
        val (base, ids) = Ops.addBlock(Jump(name = name), Block.STAR, pool.jumpers)
        val start = base.points[0]
        val points = round.flatMap { item ->
            val names = if (item.isBlock) listOf("${item.code} ${item.name}", "${item.code} ${item.second} (end)") else listOf("${item.code} ${item.name}")
            names.mapIndexed { i, n ->
                val pic = item.pictures.getOrNull(i)
                if (pic != null && pic.size == ids.size) Point(n, pic.mapIndexed { k, p -> p.copy(slotId = ids[k]) }) else start.copy(name = n)
            }
        }
        return base.copy(points = points)
    }

    /** Makes a custom pool from a jump: every point becomes a random named after the point. */
    fun fromJump(jump: Jump): DivePool = DivePool(
        jump.name, jump.slots.size,
        jump.points.mapIndexed { i, pt ->
            val order = jump.slots.map { it.id }
            PoolItem((i + 1).toString(), pt.name.ifBlank { "Formation ${i + 1}" }, pictures = listOf(order.mapNotNull { pt.pose(it) }))
        },
        minPoints = minOf(5, jump.points.size),
    )
}
