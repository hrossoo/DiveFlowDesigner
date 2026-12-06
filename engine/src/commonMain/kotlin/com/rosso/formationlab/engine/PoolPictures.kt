package com.rosso.formationlab.engine

/**
 * Formation pictures for the dive pools, written as descriptions for [Shapes.solve]. They were
 * read from the diagrams in the USPA Skydiver's Competition Manual (chapter 9, November 2026) and
 * are drawn here in this project's own style. They do not say which person flies which slot.
 */
internal object PoolPictures {
    private class Spec(val rough: String, val grips: String)

    private fun one(rough: String, grips: String) = listOf(Spec(rough, grips))

    private val fs4Randoms = mapOf(
        "A" to one("301,86,180 301,187,0 232,325,58 370,325,-59", "1h2 1h2 3l2 4l2 3h4"),              // Unipod
        "B" to one("897,123,-90 795,205,90 1022,205,-90 920,285,90", "1h2 3l1 3h4 2l4"),                // Stairstep Diamond
        "C" to one("245,97,0 163,238,66 322,237,-61 432,293,-61", "2l1 3l1 2h3 4l3 4l3"),               // Murphy Flake
        "D" to one("225,145,-141 372,137,-44 258,283,180 342,270,0", "2l1 1l3 4l2 4l3"),                // Yuan
        "E" to one("232,125,45 342,150,180 258,262,0 370,287,-136", "1l2 3l1 3h2 2l4 4l3"),             // Meeker
        "F" to one("175,155,180 258,260,0 342,155,180 425,260,0", "1h2 2h3 3h4"),                       // Open Accordion
        "G" to one("170,212,90 290,212,90 383,198,0 465,215,180", "1l2 1l2 2h3 2l3 3l4 4l3"),           // Cataccord
        "H" to one("295,77,-90 255,187,30 360,190,-34 303,305,0", "1h2 3l1 2h3 4l2 4l3"),               // Bow
        "J" to one("310,103,90 198,195,0 402,205,180 290,307,-90", "2l1 1l3 3l4 4l2"),                  // Donut
        "K" to one("195,160,180 205,250,90 325,250,90 422,268,180", "1l2 1a2 2l3 2l3 3l4 3a4"),         // Hook
        "L" to one("250,85,90 365,85,90 232,175,0 232,297,0", "1l2 1l2 3l1 3a1 4l3 4l3"),               // Adder
        "M" to one("300,115,180 207,208,90 392,208,-90 300,300,0", "1h2 1h3 2h4 3h4"),                  // Star
        "N" to one("303,132,0 392,145,-90 303,265,0 207,272,90", "3l1 3l1 2a1 2l1 4a3 4l3"),            // Crank
        "O" to one("265,145,90 365,155,180 365,265,0 265,270,90", "2h3 2h3 1l2 1a2 4a3 4l3"),           // Satellite
        "P" to one("192,148,0 280,158,-90 292,250,0 378,258,-90", "2a1 2l1 3a2 3l2 4a3 4l3"),           // Sidebody
        "Q" to one("192,140,0 340,140,0 267,255,0 412,255,0", "3l1 3l2 4l2"),                           // Phalanx
    )

    /** Pictures for an item of the 4-way FS pool, or none if it has not been drawn yet. */
    fun fs4(code: String): List<List<Pose>> = fs4Randoms[code]?.map { Shapes.solve(it.rough, it.grips).poses } ?: emptyList()

    /** Anything wrong with the descriptions, for the tests. */
    fun problems(): List<String> = fs4Randoms.flatMap { (code, specs) -> specs.flatMap { s -> Shapes.solve(s.rough, s.grips).problems.map { "FS4 $code: $it" } } }
}
