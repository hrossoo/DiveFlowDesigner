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
    /** Where each picture is seen from, when it is not from above. Same order as [pictures]. */
    val views: List<View> = emptyList(),
) {
    val isBlock get() = second != null
    val points get() = if (isBlock) 2 else 1
}

/**
 * A set of formations to draw rounds from. A round is drawn until it has at least [minPoints]
 * scoring formations ("five or six, whichever is drawn first" is minPoints = 5). [finalItem], if
 * set, is not drawn: it is the whole of the last scheduled round.
 */
@Serializable
data class DivePool(
    val name: String,
    val jumpers: Int,
    val items: List<PoolItem>,
    val minPoints: Int = 5,
    val flying: Flying = Flying.BELLY,
    val rounds: Int = 10,
    val finalItem: PoolItem? = null,
)

/** A competition class: which rule set, which discipline, which class, and the pool it draws from. */
class DrawClass(val association: String, val discipline: String, val category: String, val pool: DivePool, val note: String = "")

object Pools {
    const val USPA = "USPA"
    const val FAI = "FAI-ISC"

    private const val LETTERS = "ABCDEFGHJKLMNOPQ" // randoms are lettered A to Q with no I

    private fun randoms(vararg names: String) = names.mapIndexed { i, n -> PoolItem(LETTERS[i].toString(), n) }

    /** Blocks numbered from 1. "Start/End" names a block whose two formations differ. */
    private fun blocks(vararg names: String) = names.mapIndexed { i, n ->
        val parts = n.split('/')
        PoolItem((i + 1).toString(), parts[0], parts.getOrElse(1) { parts[0] })
    }

    private fun List<PoolItem>.only(codes: String) = codes.split(',').map { it.trim() }.toSet().let { keep -> filter { it.code in keep } }
    private fun List<PoolItem>.except(codes: String) = codes.split(',').map { it.trim() }.toSet().let { drop -> filter { it.code !in drop } }

    // Formation names and class rules below are from the USPA Skydiver's Competition Manual,
    // chapter 9 (edition dated November 2026), appendices C to N and section 4.2.
    private val fs4Blocks = blocks(
        "Molar", "Sidebody Donut/Side Flake Donut", "Side Flake Opal/Turf", "Monopod", "Opal", "Stardian", "Sidebuddies",
        "Canadian Tee", "Cat+Accordion", "Diamond/Bunyip", "Photon", "Bundy", "Mixed Accordion", "Bipole", "Caterpillar",
        "Compressed/Box", "Danish Tee/Murphy", "Zircon", "Ritz/Icepick", "Zipper", "Zig Zag/Marquis", "Tee/Chinese Tee",
    )
    private val fs4Randoms = randoms(
        "Unipod", "Stairstep Diamond", "Murphy Flake", "Yuan", "Meeker", "Open Accordion", "Cataccord", "Bow",
        "Donut", "Hook", "Adder", "Star", "Crank", "Satellite", "Sidebody", "Phalanx",
    )
    /** The 4-way FS pool with whatever pictures have been drawn so far. */
    private val fs4All = (fs4Blocks + fs4Randoms).map { it.copy(pictures = PoolPictures.of("FS4", it), views = PoolPictures.views("FS4", it)) }
    private val fs4BlocksDrawn = fs4All.filter { it.isBlock }
    private val fs4RandomsDrawn = fs4All.filter { !it.isBlock }

    private val fs8Blocks = blocks(
        "Donut Flake", "Swiss Bear", "Double Chinese Tees/Double Donuts", "Snowflake/In-Out", "Opposed Crank", "Star", "Nacho",
        "Frisbee", "Taj/Mahal", "Donut", "Norwegian Box/Norwegian Donut", "Stereo Bipoles", "Double Satellite", "Zippered Opals",
        "Zippers/Double Yuans", "Canadian Tees/Monopods", "Buzzard", "Sidebody Donut", "Compressed Diamonds",
        "Cat Diamond/Cat Accordion", "Free Bear/Eye", "Old Bone/Compressed Stairstep Diamonds",
    )
    private val fs8Randoms = randoms(
        "Caterpillar", "Stairstep", "Hourglass", "Hope Diamond", "Rubik", "Diamond Flake", "Arrowhead", "Iroquois",
        "Springbok", "Double Meekers", "Open Facing Diamond", "Double Spiders", "Zipper Flake", "Compressed Accordion", "Venus", "Compass",
    )
    private val fs8All = (fs8Blocks + fs8Randoms).map { it.copy(pictures = PoolPictures.of("FS8", it), views = PoolPictures.views("FS8", it)) }
    private val fs8BlocksDrawn = fs8All.filter { it.isBlock }
    private val fs8RandomsDrawn = fs8All.filter { !it.isBlock }

    private val fs16Blocks = blocks(
        "Twin Zips", "Stereo Bipole", "Quadra Diamonds/Sidebody Diamonds", "Snowflake/In-Out", "Nairobi", "Lines and Loops/Loops and Lines",
        "Stairstep Arrowhead", "Macho Nacho", "Rose/Donut Flake", "Tumbleweeds", "Ask/Jack", "Hip/Hop",
    )
    private val fs16Randoms = randoms("Jambo", "Ruby", "Spiders", "Quasar", "Star", "Donut Jewel", "Bipolium", "Quadro Pods", "Antenna")
    private val fs10 = listOf(
        "Compressed Donut", "Tom's Texas", "Missing Tom", "Box Score", "Ottley Sword", "Raeford Dragon", "Roger Rabbit", "Star",
        "Wedge", "Out-In", "Triple Donuts", "Trapped Bear",
    ).mapIndexed { i, n -> PoolItem((i + 1).toString(), n) }
    private val vfsBlocks = blocks(
        "Arrowhead", "Claw", "HD Accordion", "Chain Gang", "Mixed Accordion", "Snowflake/End of Snowflake", "Flower", "Buddy", "Shorty",
        "Mixed Anthem", "Fun Buddies", "Pinwheel", "HD Star", "Satellite", "Bipole", "Chimmy", "Zins", "Ding", "Angry Pelican",
        "Focus Buddies", "Top Spot", "Core Buddies",
    )
    private val vfsRandoms = randoms(
        "Cross", "Gulley", "Shoeshine", "Box", "Wave", "Double Joker", "Mixed Star", "T-Bird", "Flock", "Anchor", "Rebel",
        "Chemtrails", "Double Rebel", "Trident", "Cortex", "Mixed Wave",
    )
    private val vfsAll = (vfsBlocks + vfsRandoms).map { it.copy(pictures = PoolPictures.of("VFS", it), views = PoolPictures.views("VFS", it)) }
    private val vfsBlocksDrawn = vfsAll.filter { it.isBlock }
    private val vfsRandomsDrawn = vfsAll.filter { !it.isBlock }

    private val mfsBlocks = blocks(
        "Double 69", "Head-down Star", "Oil Drill", "Cogwheel", "Upright Auger", "Gears", "Periscope", "Bison", "Turnstile",
        "Flat Stairstep", "Mova/Tickle-Toes", "Mixed Star", "Arrow", "WindMarp", "Flip/Flop", "Rock/Cradle", "Rolly/Polly",
        "Dueling Dragons", "Mixed Turnstile", "Jelly Roll", "Hat Check", "Tap-Tap",
    )
    private val mfsRandoms = randoms(
        "MindWarp", "Double Spock", "Vertical Compressed", "Thermometer", "Vice Versa", "Belgian Waffle", "T-Square", "Tetris",
        "Upright Star", "Belly Star", "Waffle Maker", "Caterpillar", "Half Rebel", "Versa Vice", "Upright Half Rebel", "Mixed Cat",
    )

    private val mfsAll = (mfsBlocks + mfsRandoms).map { it.copy(pictures = PoolPictures.of("MFS", it), views = PoolPictures.views("MFS", it)) }
    private val mfsBlocksDrawn = mfsAll.filter { it.isBlock }
    private val mfsRandomsDrawn = mfsAll.filter { !it.isBlock }

    private fun cls(assoc: String, discipline: String, category: String, jumpers: Int, flying: Flying, items: List<PoolItem>, minPoints: Int, rounds: Int, note: String = "", final: PoolItem? = null) =
        DrawClass(assoc, discipline, category, DivePool("$assoc $discipline $category".trim(), jumpers, items, minPoints, flying, rounds, final), note)

    private const val FS4 = "4-way FS"
    private const val FS8 = "8-way FS"
    private const val VFS = "4-way VFS"
    private const val MFS = "2-way MFS"

    /** Every class the generator knows, in the order shown to the person. */
    val CLASSES: List<DrawClass> = listOf(
        cls(USPA, FS4, "Open", 4, Flying.BELLY, fs4BlocksDrawn + fs4RandomsDrawn, 5, 10),
        cls(USPA, FS4, "Advanced", 4, Flying.BELLY, fs4BlocksDrawn + fs4RandomsDrawn, 5, 10),
        cls(USPA, FS4, "Intermediate", 4, Flying.BELLY, fs4BlocksDrawn.only("1,2,4,6,7,8,9,11,13,14,15,18,19,20,21,22") + fs4RandomsDrawn, 4, 10),
        cls(USPA, FS4, "Beginner", 4, Flying.BELLY, fs4BlocksDrawn.only("1,2,4,6,7,9,13,21") + fs4RandomsDrawn, 3, 10),
        cls(USPA, FS8, "Open", 8, Flying.BELLY, fs8BlocksDrawn + fs8RandomsDrawn, 5, 10),
        cls(USPA, FS8, "Advanced", 8, Flying.BELLY, fs8BlocksDrawn + fs8RandomsDrawn, 5, 10),
        cls(USPA, FS8, "Intermediate", 8, Flying.BELLY, fs8BlocksDrawn.only("1,3,4,5,6,7,8,10,13,14,16,17,18,19,21") + fs8RandomsDrawn, 4, 10),
        cls(USPA, "10-way FS", "", 10, Flying.BELLY, fs10.filter { it.name != "Star" }, 1, 6, "One formation a round. The Star is always the last scheduled round.", fs10.first { it.name == "Star" }),
        cls(USPA, "16-way FS", "", 16, Flying.BELLY, fs16Blocks + fs16Randoms, 3, 6),
        cls(USPA, VFS, "Open", 4, Flying.MIXED, vfsBlocksDrawn + vfsRandomsDrawn, 5, 10),
        cls(USPA, VFS, "Advanced", 4, Flying.MIXED, vfsBlocksDrawn.only("1,2,3,4,7,8,9,11,12,13,14,16,17,18,20,21,22") + vfsRandomsDrawn.only("A,B,C,E,J,K,L,Q"), 4, 10),
        cls(USPA, VFS, "Intermediate", 4, Flying.MIXED, vfsBlocksDrawn.only("1,2,3,7,8,12,13,14,21,22") + vfsRandomsDrawn.only("A,B,E,J,L"), 3, 6),
        cls(USPA, MFS, "Open", 2, Flying.MIXED, mfsBlocksDrawn + mfsRandomsDrawn, 5, 10),
        cls(USPA, MFS, "Advanced", 2, Flying.MIXED, mfsBlocksDrawn.except("4,12,13,16") + mfsRandomsDrawn.except("A,F,P"), 4, 10),
        cls(USPA, MFS, "Intermediate", 2, Flying.MIXED, mfsBlocksDrawn.only("5,6,7,8,10,17,20,22") + mfsRandomsDrawn.only("D,G,H,J,K,L,M,Q"), 3, 6),
        // The international Open classes use the same pools as USPA Open.
        cls(FAI, FS4, "Open", 4, Flying.BELLY, fs4BlocksDrawn + fs4RandomsDrawn, 5, 10, "Same pool as USPA Open."),
        cls(FAI, FS8, "Open", 8, Flying.BELLY, fs8BlocksDrawn + fs8RandomsDrawn, 5, 10, "Same pool as USPA Open."),
        cls(FAI, VFS, "Open", 4, Flying.MIXED, vfsBlocksDrawn + vfsRandomsDrawn, 5, 10, "Same pool as USPA Open."),
    )

    fun find(association: String, discipline: String, category: String): DrawClass? =
        CLASSES.firstOrNull { it.association == association && it.discipline == discipline && it.category == category }

    /**
     * Draws rounds the way a competition draw works: everything goes in one container and is drawn
     * without being put back; when the container runs dry the whole pool goes back in; a formation
     * that would repeat inside one round is put back. Each round stops once it has at least
     * [DivePool.minPoints]. With [tieBreak], one extra round is drawn after the scheduled ones.
     */
    fun draw(pool: DivePool, rounds: Int, rng: Random = Random.Default, tieBreak: Boolean = false): List<List<PoolItem>> {
        if (pool.items.isEmpty()) return emptyList()
        var bag = pool.items.shuffled(rng).toMutableList()
        fun round(): List<PoolItem> {
            val round = ArrayList<PoolItem>()
            while (round.sumOf { it.points } < pool.minPoints) {
                if (bag.isEmpty()) bag = pool.items.shuffled(rng).toMutableList()
                val next = bag.firstOrNull { it !in round } ?: break // nothing new left to draw
                bag.remove(next)
                round += next
            }
            return round
        }
        val out = (1..rounds).map { n -> if (n == rounds && pool.finalItem != null && rounds == pool.rounds) listOf(pool.finalItem) else round() }
        return if (tieBreak) out + listOf(round()) else out
    }

    fun describe(round: List<PoolItem>): String = round.joinToString(" - ") { it.code }

    /** Turns a drawn round into a jump with one point per formation. */
    fun build(pool: DivePool, round: List<PoolItem>, name: String): Jump {
        val (base, ids) = Ops.addBlock(Jump(name = name, flying = pool.flying), Block.STAR, pool.jumpers, Vec.ZERO, pool.flying)
        val start = base.points[0]
        val points = round.flatMap { item ->
            val names = if (!item.isBlock) listOf("${item.code} ${item.name}")
            else if (item.second == item.name) listOf("${item.code} ${item.name}", "${item.code} ${item.name} (after the inter)")
            else listOf("${item.code} ${item.name}", "${item.code} ${item.second}")
            names.mapIndexed { i, n ->
                val pic = item.pictures.getOrNull(i)
                if (pic != null && pic.size == ids.size) Point(n, pic.mapIndexed { k, p -> p.copy(slotId = ids[k]) }, item.views.getOrElse(i) { View.TOP }) else start.copy(name = n)
            }
        }
        // Pictures do not say who flies where, so let everyone take the nearest place from point to point.
        return Puzzler.solve(base.copy(points = points))
    }

    /** Makes a custom pool from a jump: every point becomes a random named after the point. */
    fun fromJump(jump: Jump): DivePool = DivePool(
        jump.name, jump.slots.size,
        jump.points.mapIndexed { i, pt ->
            val order = jump.slots.map { it.id }
            PoolItem((i + 1).toString(), pt.name.ifBlank { "Formation ${i + 1}" }, pictures = listOf(order.mapNotNull { pt.pose(it) }))
        },
        minPoints = minOf(5, jump.points.size),
        flying = jump.flying,
    )
}
