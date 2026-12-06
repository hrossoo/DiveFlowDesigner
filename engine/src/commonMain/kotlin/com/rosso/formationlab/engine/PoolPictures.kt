package com.rosso.formationlab.engine

/**
 * Formation pictures for the dive pools, written as descriptions for [Shapes.solve]. They were
 * read from the diagrams in the USPA Skydiver's Competition Manual (chapter 9, November 2026) and
 * are drawn here in this project's own style. They do not say which person flies which slot.
 *
 * One line per picture: "CODE | units per metre | rough | grips". A random's code is the pool and
 * its letter (FS4-M). A block has two pictures, its start and its end (FS4-3a, FS4-3b).
 */
internal object PoolPictures {
    private class Spec(val rough: String, val grips: String, val units: Double)

    private val FS4 = """
        # Unipod
        FS4-A | 60 | 301,86,180 301,187,0 232,325,58 370,325,-59 | 1h2 1h2 3l2 4l2 3h4
        # Stairstep Diamond
        FS4-B | 60 | 897,123,-90 795,205,90 1022,205,-90 920,285,90 | 1h2 3l1 3h4 2l4
        # Murphy Flake
        FS4-C | 60 | 245,97,0 163,238,66 322,237,-61 432,293,-61 | 2l1 3l1 2h3 4l3 4l3
        # Yuan
        FS4-D | 60 | 225,145,-141 372,137,-44 258,283,180 342,270,0 | 2l1 1l3 4l2 4l3
        # Meeker
        FS4-E | 60 | 232,125,45 342,150,180 258,262,0 370,287,-136 | 1l2 3l1 3h2 2l4 4l3
        # Open Accordion
        FS4-F | 60 | 175,155,180 258,260,0 342,155,180 425,260,0 | 1h2 2h3 3h4
        # Cataccord
        FS4-G | 60 | 170,212,90 290,212,90 383,198,0 465,215,180 | 1l2 1l2 2h3 2l3 3l4 4l3
        # Bow
        FS4-H | 60 | 295,77,-90 255,187,30 360,190,-34 303,305,0 | 1h2 3l1 2h3 4l2 4l3
        # Donut
        FS4-J | 60 | 310,103,90 198,195,0 402,205,180 290,307,-90 | 2l1 1l3 3l4 4l2
        # Hook
        FS4-K | 60 | 195,160,180 205,250,90 325,250,90 422,268,180 | 1l2 1a2 2l3 2l3 3l4 3a4
        # Adder
        FS4-L | 60 | 250,85,90 365,85,90 232,175,0 232,297,0 | 1l2 1l2 3l1 3a1 4l3 4l3
        # Star
        FS4-M | 60 | 300,115,180 207,208,90 392,208,-90 300,300,0 | 1h2 1h3 2h4 3h4
        # Crank
        FS4-N | 60 | 303,132,0 392,145,-90 303,265,0 207,272,90 | 3l1 3l1 2a1 2l1 4a3 4l3
        # Satellite
        FS4-O | 60 | 265,145,90 365,155,180 365,265,0 265,270,90 | 2h3 2h3 1l2 1a2 4a3 4l3
        # Sidebody
        FS4-P | 60 | 192,148,0 280,158,-90 292,250,0 378,258,-90 | 2a1 2l1 3a2 3l2 4a3 4l3
        # Phalanx
        FS4-Q | 60 | 192,140,0 340,140,0 267,255,0 412,255,0 | 3l1 3l2 4l2
    """

    private val FS8 = """
        # Caterpillar
        FS8-A | 55 | 90,432,57 175,378,57 258,325,57 340,270,57 423,217,57 505,163,57 583,112,57 665,62,57 | 1l2 1l2 2l3 2l3 3l4 3l4 4l5 4l5 5l6 5l6 6l7 6l7 7l8 7l8
        # Stairstep
        FS8-B | 55 | 303,45,0 240,140,0 367,140,0 303,237,0 430,237,0 367,330,0 497,330,0 430,427,0 | 2l1 3l1 4l2 4l3 5l3 6l4 6l5 7l5 8l6 8l7
        # Hourglass
        FS8-C | 55 | 365,160,180 365,335,0 242,250,-90 490,250,90 120,188,-114 120,312,-68 615,188,114 615,312,68 | 1l3 1l4 2l3 2l4 3l5 3l6 5h6 4l7 4l8 7h8
        # Hope Diamond
        FS8-D | 55 | 363,70,180 255,162,-90 475,162,90 125,245,-90 605,245,90 255,330,-90 475,330,90 365,425,0 | 1l2 1l3 2l4 3l5 6l4 7l5 8l6 8l7
        # Rubik
        FS8-E | 55 | 325,120,0 412,135,180 153,258,180 240,243,0 490,258,180 578,243,0 325,372,0 412,385,180 | 1l2 2l1 4l3 3l4 6l5 5l6 7l8 8l7 4l1 2l5 7l4 5l8
        # Diamond Flake
        FS8-F | 55 | 358,85,-90 378,170,90 118,247,90 255,247,90 478,255,-90 612,255,-90 358,333,-90 378,418,90 | 3l4 3l4 6l5 6l5 1l2 2l1 7l8 8l7 4l2 4h7 5h2 5l7
        # Arrowhead
        FS8-G | 55 | 192,78,-43 342,108,-43 492,135,-43 222,230,-43 372,258,-43 522,290,-43 252,378,-43 402,410,-43 | 2l1 3l2 4l1 5l2 5l4 6l3 6l5 7l4 8l5 8l7
        # Iroquois
        FS8-H | 55 | 238,130,0 325,155,180 410,130,0 497,155,180 182,272,-28 290,370,-98 425,375,-93 555,285,-158 | 1l2 2l1 2l3 3l2 3l4 4l3 5l1 6l5 7l6 8l7 4l8
        # Springbok
        FS8-J | 55 | 140,170,-43 285,185,-140 430,170,-43 575,185,-140 155,320,42 300,335,135 445,320,42 590,335,135 | 2l1 3l2 4l3 5l6 6l7 7l8 5l1 2l6 7l3 4l8
        # Double Meekers
        FS8-K | 55 | 195,90,48 292,118,180 225,225,-19 330,235,-146 402,270,37 497,292,180 435,410,-15 543,410,-145 | 1l2 3l1 3h2 2l4 4l3 5l6 7l5 7h6 6l8 8l7 5l4
        # Open Facing Diamond
        FS8-L | 55 | 365,80,90 240,165,90 495,165,90 115,250,90 620,250,90 240,338,90 495,338,90 365,422,90 | 2l1 1l3 4l2 3l5 4l6 7l5 6l8 8l7
        # Double Spiders
        FS8-M | 55 | 197,115,0 368,115,0 540,115,0 282,245,0 455,245,0 197,370,0 368,370,0 540,370,0 | 4l1 4l2 5l2 5l3 6l4 7l4 7l5 8l5
        # Zipper Flake
        FS8-N | 55 | 178,153,106 305,190,116 440,153,106 568,190,116 178,345,77 305,310,70 440,345,77 568,310,70 | 1l2 1l2 3l4 3l4 5l6 5l6 7l8 7l8 2h6 4h8 2l3 6l7
        # Compressed Accordion
        FS8-O | 55 | 68,245,0 153,260,180 240,245,0 325,260,180 410,245,0 497,260,180 583,245,0 668,260,180 | 1l2 2l1 2l3 3l2 3l4 4l3 4l5 5l4 5l6 6l5 6l7 7l6 7l8 8l7
        # Venus
        FS8-P | 55 | 243,45,-90 160,150,180 355,133,0 270,240,90 392,280,-39 535,285,-140 410,420,36 540,422,138 | 1l2 3l1 2l4 4l3 4h5 5l3 6l5 7l5 6l8 7l8
        # Compass
        FS8-Q | 55 | 225,100,-114 510,100,114 143,262,180 595,262,180 245,400,127 490,400,-131 365,172,0 368,320,0 | 7l1 7l2 8l7 8l7 1l3 2l4 3l5 4l6 5l8 6l8
    """

    private fun parse(text: String): Map<String, Spec> = text.lines().map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .associate { line ->
            val (code, units, rough, grips) = line.split('|').map { it.trim() }
            code to Spec(rough, grips, units.toDouble())
        }

    private val all: Map<String, Spec> by lazy { parse(FS4) + parse(FS8) }

    /**
     * The pictures of one pool item: one for a random, two (start and end) for a block. Empty if
     * they have not all been drawn yet. [pool] is the prefix used in the codes, such as "FS4".
     */
    fun of(pool: String, item: PoolItem): List<List<Pose>> {
        val codes = if (item.isBlock) listOf("$pool-${item.code}a", "$pool-${item.code}b") else listOf("$pool-${item.code}")
        val specs = codes.map { all[it] ?: return emptyList() }
        return specs.map { Shapes.solve(it.rough, it.grips, it.units).poses }
    }

    /** Anything wrong with the descriptions, for the tests. */
    fun problems(): List<String> = all.flatMap { (code, s) -> Shapes.solve(s.rough, s.grips, s.units).problems.map { "$code: $it" } }

    /** How many pictures are written down, for the tests. */
    fun count(pool: String): Int = all.keys.count { it.startsWith("$pool-") }
}
