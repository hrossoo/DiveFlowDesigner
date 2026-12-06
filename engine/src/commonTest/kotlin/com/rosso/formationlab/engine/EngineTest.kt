package com.rosso.formationlab.engine

import kotlin.math.roundToLong
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EngineTest {
    private fun star(n: Int) = Ops.addBlock(Jump(), Block.STAR, n).first

    @Test
    fun starClosesEveryGrip() {
        for (n in listOf(2, 4, 8, 20)) {
            val j = star(n)
            val report = Grips.report(j, j.points[0])
            assertEquals(2 * n, report.size)
            assertTrue(report.all { it.state == HandState.GRIPPED }, "star of $n has open grips")
        }
    }

    @Test
    fun loneJumperHasFreeHandsAndAutoGripClosesAReachableGap() {
        val (j, _) = Ops.addPoses(Jump(), listOf(Pose(0, 0.0, 0.0)))
        assertTrue(Grips.report(j, j.points[0]).all { it.state == HandState.FREE })

        // Second jumper side by side but 20 cm too far for the neutral arms to meet.
        val (two, _) = Ops.addPoses(j, listOf(Pose(0, 1.55, 0.0)))
        val before = Grips.report(two, two.points[0])
        assertEquals(HandState.REACHABLE, before.first { it.slotId == 1 && !it.left }.state)
        val after = Ops.autoGrip(two, 0, null)
        val closed = Grips.report(after, after.points[0])
        assertEquals(HandState.GRIPPED, closed.first { it.slotId == 1 && !it.left }.state)
        assertEquals(HandState.GRIPPED, closed.first { it.slotId == 2 && it.left }.state)
    }

    @Test
    fun blocksHaveExpectedSizes() {
        assertEquals(4, Ops.blockPoses(Block.DIAMOND, 9).size)
        assertEquals(6, Ops.blockPoses(Block.DONUT, 6).size)
        assertEquals(5, Ops.blockPoses(Block.ZIPPER, 5).size)
        val donut = Ops.addBlock(Jump(), Block.DONUT, 4).first
        assertTrue(Grips.report(donut, donut.points[0]).any { it.state == HandState.GRIPPED })
    }

    @Test
    fun moveAndRotateOnlyTouchTheSelectionInOnePoint() {
        var j = Ops.addPoint(star(4), 0)
        j = Ops.move(j, 1, setOf(1), Vec(2.0, 0.0))
        assertEquals(j.points[0].pose(1)!!.x + 2.0, j.points[1].pose(1)!!.x, 1e-9)
        assertEquals(j.points[0].pose(2), j.points[1].pose(2))
        val r = Ops.rotate(j, 0, setOf(1, 2, 3, 4), 90.0)
        val c0 = Ops.centroid(j.points[0], setOf(1, 2, 3, 4))
        val c1 = Ops.centroid(r.points[0], setOf(1, 2, 3, 4))
        assertEquals(c0.x, c1.x, 1e-9); assertEquals(c0.y, c1.y, 1e-9)
        assertEquals(normDeg(j.points[0].pose(1)!!.heading + 90), r.points[0].pose(1)!!.heading, 1e-9)
        assertEquals(45.0, snapAngle(50.0))
    }

    @Test
    fun symmetryCopiesTheSectionAroundTheCentre() {
        val (j, ids) = Ops.addPoses(Jump(), listOf(Pose(0, 0.0, -3.0), Pose(0, 0.5, -4.0, 30.0)))
        val (s, made) = Ops.symmetrize(j, ids.toSet(), 4, mirror = false)
        assertEquals(8, s.slots.size); assertEquals(6, made.size)
        val p = s.points[0].pose(made[0])!!
        assertEquals(3.0, p.x, 1e-9); assertEquals(0.0, p.y, 1e-9); assertEquals(90.0, p.heading, 1e-9)

        val (m, mm) = Ops.symmetrize(j, ids.toSet(), 2, mirror = true)
        val q = m.points[0].pose(mm[1])!! // mirror of (0.5,-4, 30deg) turned half a circle
        assertEquals(0.5, q.x, 1e-9); assertEquals(4.0, q.y, 1e-9); assertEquals(150.0, q.heading, 1e-9)
    }

    @Test
    fun historyUndoesAndRedoesWithoutLimit() {
        val h = History(0)
        for (i in 1..500) h.push(i)
        repeat(500) { h.undo() }
        assertEquals(0, h.current); assertFalse(h.canUndo)
        h.redo(); assertEquals(1, h.current)
        h.push(99); assertFalse(h.canRedo)
    }

    @Test
    fun hungarianFindsTheCheapestAssignment() {
        val cost = arrayOf(doubleArrayOf(4.0, 1.0, 3.0), doubleArrayOf(2.0, 0.0, 5.0), doubleArrayOf(3.0, 2.0, 2.0))
        val pick = Puzzler.assign(cost)
        assertEquals(5.0, pick.indices.sumOf { cost[it][pick[it]] }, 1e-9)
        assertEquals(3, pick.toSet().size)
    }

    @Test
    fun puzzlerShortensTravelAndKeepsThePicture() {
        var j = Ops.addPoint(star(8), 0)
        // Second point is the same star turned half a circle: everyone would cross the middle.
        j = Ops.rotate(j, 1, j.slots.map { it.id }.toSet(), 180.0)
        val before = Puzzler.totalTravel(j)
        val solved = Puzzler.solve(j)
        assertTrue(before > 1.0)
        assertEquals(0.0, Puzzler.totalTravel(solved), 1e-6)
        fun picture(p: Point) = p.poses.map { Triple((it.x * 1e6).roundToLong(), (it.y * 1e6).roundToLong(), it.heading.roundToLong()) }.toSet()
        assertEquals(picture(j.points[1]), picture(solved.points[1]))
        assertEquals(j.slots.map { it.id }.toSet(), solved.points[1].poses.map { it.slotId }.toSet())
    }

    @Test
    fun tunnelFitDependsOnSize() {
        val j = star(8)
        assertFalse(Space.fitsTunnel(j, j.points[0], 12.0))
        assertTrue(Space.fitsTunnel(j, j.points[0], 32.0))
        val c = Space.enclosing(j, j.points[0])
        assertTrue(c.center.len() < 0.05 && c.radius > 1.5)
    }

    @Test
    fun aPersonIsNeverInTwoSlots() {
        var j = Manifest.setRoster(star(4), "Ana\nBo\n\nAna\n Cy ")
        assertEquals(3, j.roster.size); assertEquals(3, Manifest.countNames("Ana\nBo\n\nAna\n Cy "))
        j = Manifest.assignPerson(j, 1, j.roster[0].id)
        j = Manifest.assignPerson(j, 2, j.roster[0].id)
        assertNull(j.slot(1)!!.personId); assertEquals(j.roster[0].id, j.slot(2)!!.personId)
        j = Manifest.addAircraft(j, "Otter", 2)
        j = Manifest.assignAircraft(j, setOf(1, 2, 3), j.aircraft[0].id)
        assertTrue(Manifest.issues(j).any { it.contains("holds 2") })
        assertTrue(Manifest.text(j).contains("Otter (lead): 3"))
        // Dropping someone from the roster frees their slot.
        assertNull(Manifest.setRoster(j, "Bo").slot(2)!!.personId)
    }

    @Test
    fun drawsFollowThePointRuleAndDoNotRepeatEarly() {
        val open = Pools.find(Pools.USPA, "4-way FS", "Open")!!.pool
        assertEquals(38, open.items.size); assertEquals(22, open.items.count { it.isBlock })
        val rounds = Pools.draw(open, 6, Random(7))
        for (r in rounds) assertTrue(r.sumOf { it.points } in 5..6)
        val firstFive = rounds.take(5).flatten()
        assertEquals(firstFive.size, firstFive.toSet().size)
        val jump = Pools.build(open, rounds[0], "Round 1")
        assertEquals(rounds[0].sumOf { it.points }, jump.points.size)
        assertEquals(4, jump.slots.size)
        assertEquals(7, Pools.draw(open, 6, Random(7), tieBreak = true).size)
    }

    @Test
    fun everyClassDrawsFromItsOwnPoolWithItsOwnPointCount() {
        fun codes(assoc: String, d: String, c: String) = Pools.find(assoc, d, c)!!.pool
        // Pool sizes straight from the rules: blocks + randoms.
        val sizes = mapOf(
            "4-way FS/Intermediate" to (16 to 16), "4-way FS/Beginner" to (8 to 16), "8-way FS/Intermediate" to (15 to 16),
            "16-way FS/" to (12 to 9), "4-way VFS/Advanced" to (17 to 8), "4-way VFS/Intermediate" to (10 to 5),
            "2-way MFS/Open" to (22 to 16), "2-way MFS/Advanced" to (18 to 13), "2-way MFS/Intermediate" to (8 to 8),
        )
        for ((key, want) in sizes) {
            val (d, c) = key.split('/')
            val p = codes(Pools.USPA, d, c)
            assertEquals(want, p.items.count { it.isBlock } to p.items.count { !it.isBlock }, key)
        }
        assertFalse(codes(Pools.USPA, "4-way FS", "Beginner").items.any { it.code == "8" })
        assertFalse(codes(Pools.USPA, "2-way MFS", "Advanced").items.any { it.code in setOf("A", "F", "P", "4", "12", "13", "16") })
        assertEquals("Molar", codes(Pools.USPA, "4-way FS", "Open").items.first { it.code == "1" }.name)
        assertEquals("Turf", codes(Pools.USPA, "4-way FS", "Open").items.first { it.code == "3" }.second)

        for (cls in Pools.CLASSES) {
            val p = cls.pool
            val draw = Pools.draw(p, p.rounds, Random(11), tieBreak = true)
            assertEquals(p.rounds + 1, draw.size, p.name)
            draw.forEachIndexed { n, r ->
                assertEquals(r.size, r.toSet().size, "${p.name} round ${n + 1} repeats a formation")
                if (p.finalItem != null && n == p.rounds - 1) assertEquals(listOf(p.finalItem), r)
                else assertTrue(r.sumOf { it.points } in p.minPoints..p.minPoints + 1, "${p.name} round ${n + 1}: ${Pools.describe(r)}")
            }
            val jump = Pools.build(p, draw[0], "x")
            assertEquals(p.jumpers, jump.slots.size, p.name); assertEquals(p.flying, jump.flying)
        }
        // 10-way: one formation a round, the Star only ever as round 6.
        val ten = codes(Pools.USPA, "10-way FS", "")
        val d = Pools.draw(ten, 6, Random(3), tieBreak = true)
        assertTrue(d.all { it.size == 1 }); assertEquals("Star", d[5][0].name); assertEquals(1, d.flatten().count { it.name == "Star" })
        assertEquals(18, Pools.CLASSES.size)
    }

    @Test
    fun customPoolKeepsItsPicturesAndFilesRoundTrip() {
        var j = Ops.addPoint(star(4), 0)
        j = Ops.renamePoint(Ops.move(j, 1, setOf(1), Vec(1.0, 1.0)), 1, "Offset")
        val pool = JumpFile.decodePool(JumpFile.encodePool(Pools.fromJump(j)))
        val built = Pools.build(pool, listOf(pool.items[1]), "x")
        assertEquals(j.points[1].pose(1)!!.x, built.points[0].pose(1)!!.x, 1e-9)
        assertEquals(j, JumpFile.decode(JumpFile.encode(j)))
    }

    @Test
    fun interpolationTakesTheShortWayRoundAndLassoSelects() {
        val a = Point(poses = listOf(Pose(1, 0.0, 0.0, 170.0)))
        val b = Point(poses = listOf(Pose(1, 2.0, 0.0, -170.0)))
        val mid = Ops.interpolate(a, b, 0.5).pose(1)!!
        assertEquals(1.0, mid.x, 1e-9); assertEquals(180.0, mid.heading, 1e-9)
        val j = star(4)
        val box = listOf(Vec(-9.0, -9.0), Vec(9.0, -9.0), Vec(9.0, 0.1), Vec(-9.0, 0.1))
        assertEquals(3, Ops.inside(j.points[0], box).size)
        assertEquals(1, Ops.hit(j.points[0], Body.pos(j.points[0].pose(1)!!)))
    }

    @Test
    fun headUpAndHeadDownFlyersTakeHandGripsButOfferNoLegsWhenInverted() {
        for (stance in listOf(Stance.SIT, Stance.STAND, Stance.HEAD_DOWN)) {
            // Two flyers facing each other, close enough to link hands.
            var (j, ids) = Ops.addPoses(Jump(), listOf(Pose(0, 0.0, 0.6, 0.0), Pose(0, 0.0, -0.6, 180.0)), stance)
            j = Ops.autoGrip(j, 0, ids.toSet())
            assertTrue(Grips.report(j, j.points[0]).all { it.state == HandState.GRIPPED }, "$stance hands did not link")
            assertTrue(stance.vertical)
        }
        assertTrue(Body.legs(Pose(1, 0.0, 0.0), Stance.HEAD_DOWN).isEmpty())
        assertEquals(2, Body.legs(Pose(1, 0.0, 0.0), Stance.SIT).size)
        val mixed = Ops.editSlots(Ops.addBlock(Jump(), Block.STAR, 4).first, setOf(2)) { it.copy(stance = Stance.HEAD_DOWN) }
        assertEquals(Stance.HEAD_DOWN, JumpFile.decode(JumpFile.encode(mixed)).stanceOf(2))
    }

    @Test
    fun seatingSwapsInsteadOfDoublingUpAndFollowsThePlane() {
        var j = Manifest.addAircraft(Ops.addBlock(Jump(), Block.STAR, 4).first, "Otter", 6)
        val otter = j.aircraft[0]
        assertEquals(3, Seating.rows(otter)) // 6 seats, two abreast
        j = Manifest.assignAircraft(j, setOf(1, 2, 3), otter.id)
        j = Seating.autoSeat(j, otter.id)
        assertEquals(listOf(4, 5, 2), listOf(1, 2, 3).map { j.slot(it)!!.seat }) // door is rear left
        j = Seating.seat(j, 1, 2) // slot 3 is there: they swap
        assertEquals(2, j.slot(1)!!.seat); assertEquals(4, j.slot(3)!!.seat)
        assertEquals(3, Seating.occupants(j, otter.id).size)
        assertEquals(j, Seating.seat(j, 4, 1)) // slot 4 is not on a plane
        assertEquals(j, Seating.seat(j, 1, 6)) // no such seat

        // Door at the rear left: back row, left column leaves first.
        assertEquals(2 to 0, Seating.doorSeat(otter))
        assertEquals(listOf(3, 2, 1), Seating.exitOrder(j, otter.id).map { it.id })

        // Changing plane, shrinking the plane, or removing it frees the seat.
        j = Manifest.addAircraft(j, "Caravan", 4)
        assertNull(Manifest.assignAircraft(j, setOf(1), j.aircraft[1].id).slot(1)!!.seat)
        assertNull(Manifest.updateAircraft(j, otter.copy(capacity = 2)).slot(1)!!.seat)
        assertNull(Manifest.removeAircraft(j, otter.id).slot(2)!!.seat)
        assertEquals(1, Seating.clear(j, otter.id).let { c -> Seating.unseated(c, otter.id).size } - 2)
    }

    @Test
    fun planeTypesAreSaneAndCarryTheirDoor() {
        assertTrue(Planes.TYPES.size >= 10)
        for (t in Planes.TYPES) {
            assertTrue(t.doorWidth in 0.5..3.0 && t.doorHeight in 0.5..3.0, t.name)
            assertTrue(t.jumpers >= 3 && t.abreast in 1..4 && t.doorAt in 0.0..1.0, t.name)
        }
        assertEquals(Planes.TYPES.size, Planes.TYPES.map { it.name }.toSet().size)
        val j = Manifest.addAircraft(Jump(), Planes.TYPES[0])
        assertEquals(Planes.TYPES[0].doorWidth, j.aircraft[0].doorWidth)
        assertTrue(j.aircraft[0].lead)
        assertEquals(j, JumpFile.decode(JumpFile.encode(j)))
        assertEquals("1.42 x 1.27 m (56 x 50 in)", Planes.describeDoor(1.42, 1.27))
    }

    @Test
    fun fixedDecimalsFormatTheSameEverywhere() {
        assertEquals("1.42", fixed(1.4249, 2)); assertEquals("1.30", fixed(1.3, 2)); assertEquals("0.07", fixed(0.069, 2))
        assertEquals("12", fixed(11.6, 0)); assertEquals("-0.50", fixed(-0.5, 2)); assertEquals("0.00", fixed(-0.001, 2))
    }

    @Test
    fun basesCloseTheirGripsInEveryBodyPosition() {
        for (stance in listOf(Stance.BELLY, Stance.SIT, Stance.HEAD_DOWN)) for (n in listOf(4, 6, 10)) {
            val j = Ops.addBlock(Jump(), Block.STAR, n, stance = stance).first
            assertEquals(n, j.slots.size)
            assertTrue(j.slots.all { it.stance == stance })
            assertTrue(Grips.report(j, j.points[0]).all { it.state == HandState.GRIPPED }, "$n-way $stance base has open grips")
        }
    }

    @Test
    fun draggingSnapsToTheGridAndOntoGrips() {
        val (j, _) = Ops.addPoses(Jump(), listOf(Pose(0, 0.0, 0.0), Pose(0, 5.0, 0.0)))
        // Grid only: the held jumper lands on a quarter-metre crossing.
        val g = Ops.snapDrag(j, 0, setOf(2), 2, Vec(0.11, -0.38), Body.GRID, grip = false)
        assertEquals(5.0, 5.0 + g.x, 1e-9); assertEquals(-0.5, g.y, 1e-9)
        // No snapping asked for: the drag is untouched.
        assertEquals(Vec(0.11, -0.38), Ops.snapDrag(j, 0, setOf(2), 2, Vec(0.11, -0.38), null, grip = false))

        // Grip: drop jumper 2 beside jumper 1, 12 cm short of the hands meeting; it closes the gap.
        val handR = Body.hand(Pose(0, 0.0, 0.0), Stance.BELLY, false).x
        val nearly = Vec(2 * handR + 0.12 - 5.0, 0.03)
        val d = Ops.snapDrag(j, 0, setOf(2), 2, nearly, null, grip = true)
        val after = Ops.move(j, 0, setOf(2), d)
        val report = Grips.report(after, after.points[0])
        assertEquals(HandState.GRIPPED, report.first { it.slotId == 2 && it.left }.state)
        assertEquals(HandState.GRIPPED, report.first { it.slotId == 1 && !it.left }.state)
        // Far from anyone, grip snapping changes nothing.
        assertEquals(Vec(1.0, 3.0), Ops.snapDrag(j, 0, setOf(2), 2, Vec(1.0, 3.0), null, grip = true))
    }

    @Test
    fun peopleBookedOnTwoJumpsOfTheSameLoadAreFlagged() {
        fun jump(name: String, load: String, vararg who: String): Jump {
            var j = Manifest.setRoster(Ops.addBlock(Jump(name = name, load = load), Block.STAR, 4).first, who.joinToString("\n"))
            j.roster.forEachIndexed { i, p -> j = Manifest.assignPerson(j, i + 1, p.id) }
            return j
        }
        val a = jump("Team A", "Load 3", "Ana", "Bo")
        val b = jump("Team B", " load 3 ", "Cy", "ana ")
        val c = jump("Team C", "Load 4", "Ana")
        val unassigned = Manifest.setRoster(Ops.addBlock(Jump(name = "Team D", load = "Load 3"), Block.STAR, 4).first, "Ana")
        assertEquals(listOf("Ana is also on \"Team B\" on the same load"), Manifest.clashes(a, listOf(b, c, unassigned)))
        assertTrue(Manifest.clashes(a.copy(load = ""), listOf(b)).isEmpty()) // no load set: nothing to compare
        assertTrue(Manifest.text(a).startsWith("Team A (Load 3)"))
    }

    @Test
    fun jumpLinksRoundTripAndStayShort() {
        var j = Ops.addPoint(Ops.addBlock(Jump(name = "Sunset 4-way", load = "Load 7", tunnelFt = 14.0, flying = Flying.MIXED), Block.STAR, 4).first, 0)
        j = Ops.rotate(Ops.move(j, 1, setOf(2), Vec(1.234, -0.567)), 1, setOf(1, 2, 3, 4), 33.3)
        j = Manifest.assignPerson(Manifest.setRoster(j, "Ana\nBo"), 2, 1)
        j = Seating.autoSeat(Manifest.assignAircraft(Manifest.addAircraft(j, Planes.TYPES[0]), setOf(1, 2), 1), 1)
        j = Ops.editSlots(j, setOf(3)) { it.copy(stance = Stance.HEAD_DOWN) }
        val link = JumpLink.encode(j)
        assertTrue(link.length < 400, "link is ${link.length} characters")
        assertTrue(link.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        val back = JumpLink.decode(link)
        assertEquals(j.copy(points = emptyList()), back.copy(points = emptyList())) // everything but positions is exact
        for ((p, q) in j.points.flatMap { it.poses }.zip(back.points.flatMap { it.poses })) {
            assertEquals(p.slotId, q.slotId)
            assertEquals(p.x, q.x, 0.006); assertEquals(p.y, q.y, 0.006); assertEquals(p.heading, q.heading, 0.06)
            assertEquals(p.leftArm, q.leftArm, 0.006); assertEquals(p.rightAngle, q.rightAngle, 0.6)
        }
        assertTrue(runCatching { JumpLink.decode("not a link!") }.isFailure)
        assertTrue(runCatching { JumpLink.decode("AAAA") }.isFailure)
    }

    @Test
    fun linksMadeByVersion03StillOpen() {
        // A real link produced by release 0.3, before jumps carried a default body position.
        val old = "AQs0LXdheSBiZWxseQAAAAAEAZWb1gEAAAAAArXciw4AAAAAA_H-4gsAAAAABJWfEQAAAAACAAQBALUCkBxkZFpaArYCAIcOZGRaWgMAtgIAZGRaWgS1AgCIDmRkWloABAHaAdkBixVkZFpaAtoB2gGDB2RkWloD2QHaAYQHZGRaWgTZAdkBjBVkZFpa"
        val j = JumpLink.decode(old)
        assertEquals("4-way belly", j.name)
        assertEquals(4, j.slots.size); assertEquals(2, j.points.size)
        assertEquals(Flying.BELLY, j.flying)
        assertEquals(Flying.BELLY, JumpFile.decode("""{"name":"x","points":[{"poses":[]}]}""").flying) // old files too
    }

    @Test
    fun mixedJumpsAlternateHeadUpAndHeadDownAndStillCloseGrips() {
        for (n in listOf(4, 6, 10)) {
            val (j, _) = Ops.addBlock(Jump(flying = Flying.MIXED), Block.STAR, n, Vec.ZERO, Flying.MIXED)
            assertEquals(List(n) { if (it % 2 == 0) Stance.SIT else Stance.HEAD_DOWN }, j.slots.map { it.stance })
            assertTrue(Grips.report(j, j.points[0]).all { it.state == HandState.GRIPPED }, "$n-way mixed base has open grips")
        }
        // A fifth jumper on a mixed 5-way carries the alternation on; other ways of flying do not alternate.
        val five = Ops.addBlock(Jump(flying = Flying.MIXED), Block.STAR, 5, Vec.ZERO, Flying.MIXED).first
        assertEquals(Stance.HEAD_DOWN, Flying.MIXED.stance(five.slots.size))
        val more = Ops.addBlock(five, Block.LINE, 2, Vec(5.0, 0.0), Flying.MIXED).first
        assertEquals(listOf(Stance.HEAD_DOWN, Stance.SIT), more.slots.takeLast(2).map { it.stance })
        assertTrue(Ops.addBlock(Jump(), Block.STAR, 4, Vec.ZERO, Flying.HEAD_DOWN).first.slots.all { it.stance == Stance.HEAD_DOWN })
        assertEquals(Flying.MIXED, JumpLink.decode(JumpLink.encode(more)).flying)
    }

    @Test
    fun theShapeSolverClosesEveryGripItIsGiven() {
        // A star, given only roughly: the solver should close all four hand grips.
        val star = Shapes.solve("300,115,180 207,208,90 392,208,-90 300,300,0", "1h2 1h3 2h4 3h4")
        assertTrue(star.problems.isEmpty(), star.problems.toString())
        val (j, ids) = Ops.addPoses(Jump(), star.poses)
        val pt = j.points[0]
        assertTrue(Grips.report(j, pt).all { it.state == HandState.GRIPPED })
        assertEquals(4, ids.size)
        // A grip that cannot be read, or that asks for a jumper who is not there, is reported.
        assertTrue(Shapes.solve("0,0,0 100,0,0", "1x2").problems.isNotEmpty())
        assertTrue(Shapes.solve("0,0,0 100,0,0", "1h5").problems.isNotEmpty())
        // Two people a long way apart cannot hold hands however the solver slides them... it pulls them together instead.
        assertTrue(Shapes.solve("0,0,90 600,0,-90", "1h2").problems.isEmpty())
    }

    @Test
    fun everyDrawnPoolPictureHasItsGripsClosedAndNobodyOnTopOfAnyoneElse() {
        assertEquals(emptyList(), PoolPictures.problems())
        assertTrue(PoolPictures.count("FS4") >= 16 && PoolPictures.count("FS8") >= 16)
        val open = Pools.find(Pools.USPA, "4-way FS", "Open")!!.pool
        val drawn = open.items.filter { it.pictures.isNotEmpty() }
        assertEquals(16, drawn.count { !it.isBlock }) // all sixteen randoms
        for (item in drawn) for (pic in item.pictures) {
            assertEquals(4, pic.size, item.name)
            for (a in pic) for (b in pic) if (a.slotId < b.slotId) {
                assertTrue((Body.pos(a) - Body.pos(b)).len() > 0.5, "${item.code} ${item.name}: jumpers ${a.slotId} and ${b.slotId} overlap")
            }
        }
        val eight = Pools.find(Pools.USPA, "8-way FS", "Open")!!.pool.items.filter { it.pictures.isNotEmpty() }
        assertEquals(16, eight.count { !it.isBlock })
        for (item in eight) for (pic in item.pictures) {
            assertEquals(8, pic.size, item.name)
            for (a in pic) for (b in pic) if (a.slotId < b.slotId) {
                assertTrue((Body.pos(a) - Body.pos(b)).len() > 0.5, "8-way ${item.code} ${item.name}: jumpers ${a.slotId} and ${b.slotId} overlap")
            }
        }
        // VFS: every picture names head-down or head-up for all four flyers, and Cross and Trident match what the owner confirmed.
        val vfs = Pools.find(Pools.USPA, "4-way VFS", "Open")!!.pool
        assertEquals(38, vfs.items.count { it.pictures.isNotEmpty() })
        for (item in vfs.items) for (pic in item.pictures) {
            assertEquals(4, pic.size, item.name)
            assertTrue(pic.all { it.stance == Stance.HEAD_DOWN || it.stance == Stance.SIT }, "VFS ${item.code} ${item.name}")
        }
        assertTrue(vfs.items.first { it.code == "A" }.pictures[0].all { it.stance == Stance.HEAD_DOWN })
        assertEquals(listOf(Stance.HEAD_DOWN, Stance.SIT, Stance.HEAD_DOWN, Stance.SIT), vfs.items.first { it.code == "O" }.pictures[0].map { it.stance }) // red, blue, green, yellow
        val vfsJump = Pools.build(vfs, listOf(vfs.items.first { it.code == "O" }, vfs.items.first { it.code == "A" }), "x")
        assertEquals(2, vfsJump.points[0].poses.count { vfsJump.stanceOf(it) == Stance.HEAD_DOWN })
        assertEquals(4, vfsJump.points[1].poses.count { vfsJump.stanceOf(it) == Stance.HEAD_DOWN })
        // MFS: two flyers per picture; side views use full-length figures; Waffle Maker is one on the back and one on the belly, as the owner confirmed.
        val mfs = Pools.find(Pools.USPA, "2-way MFS", "Open")!!.pool
        assertEquals(38, mfs.items.count { it.pictures.isNotEmpty() })
        for (item in mfs.items) {
            assertEquals(item.pictures.size, item.views.size, item.name)
            item.pictures.forEachIndexed { n, pic ->
                assertEquals(2, pic.size, item.name)
                assertTrue(pic.all { it.stance != null }, "MFS ${item.code} ${item.name}")
                if (item.views[n] == View.SIDE) assertTrue(pic.all { it.stance == Stance.FULL }, "MFS ${item.code} side view")
            }
        }
        assertEquals(setOf(Stance.BACK, Stance.BELLY), mfs.items.first { it.code == "L" }.pictures[0].map { it.stance!! }.toSet())
        assertEquals(View.SIDE, mfs.items.first { it.code == "A" }.views[0]); assertEquals(View.BELOW, mfs.items.first { it.code == "N" }.views[0])
        val mfsJump = Pools.build(mfs, listOf(mfs.items.first { it.code == "A" }, mfs.items.first { it.code == "K" }), "x")
        assertEquals(listOf(View.SIDE, View.TOP), mfsJump.points.map { it.view })
        // A drawn round uses the pictures and still has one point per formation.
        val round = listOf(drawn.first { it.code == "M" }, drawn.first { it.code == "A" })
        val jump = Pools.build(open, round, "x")
        assertEquals(listOf("M Star", "A Unipod"), jump.points.map { it.name })
        assertTrue(Grips.report(jump, jump.points[0]).all { it.state == HandState.GRIPPED })
        assertEquals(setOf(1, 2, 3, 4), jump.points[1].poses.map { it.slotId }.toSet())
    }

    @Test
    fun designerFilesAreReadIntoOurJumps() {
        // Same layout as a real file, with made-up content.
        val file = """{
          "docVersion": 2, "tunnelFt": 0, "whiteBackpacks": false,
          "people": [{"name": "Ana"}, {"name": "Bo"}, {"name": "Cy"}],
          "planes": [{"id": "11111111-2222-3333-4444-555555555555", "name": "Otter", "slotCount": 21, "floaters": 8, "cameras": [], "autoColour": "#E6194B", "manualColour": null}],
          "jumpers": [
            {"color": "#F44336", "selected": false, "person": {"name": "Ana"}, "planeSlot": {"index": 7, "planeId": "11111111-2222-3333-4444-555555555555"}},
            {"color": "#0433FF", "selected": true, "person": {"name": "Dee"}, "planeSlot": {"index": 7, "planeId": "11111111-2222-3333-4444-555555555555"}},
            {"color": "#00FF00", "selected": false}
          ],
          "points": [
            {"inter": false, "slots": [
              {"angleDeg": 359.6, "origin": [4.1, 82.0], "stance": "headDown", "info": null},
              {"angleDeg": 90.0, "origin": [-82.0, 0.0], "stance": "headDown", "info": null},
              {"angleDeg": 180.0, "origin": [0.0, -164.0], "stance": "somethingNew", "info": null}]},
            {"inter": true, "slots": [
              {"angleDeg": 10.0, "origin": [0.0, 0.0], "stance": "headDown", "info": null},
              {"angleDeg": 20.0, "origin": [82.0, 0.0], "stance": "belly", "info": null},
              {"angleDeg": 30.0, "origin": [164.0, 0.0], "stance": "somethingNew", "info": null}]}
          ]
        }"""
        assertTrue(DesignerFile.looksLike(file)); assertFalse(DesignerFile.looksLike(JumpFile.encode(Jump()))); assertFalse(DesignerFile.looksLike("nonsense"))
        val got = DesignerFile.decode(file, "Record attempt")
        val j = got.jump
        assertEquals("Record attempt", j.name) // no title in the file, so the given name is used
        assertEquals(listOf("Ana", "Bo", "Cy", "Dee"), j.roster.map { it.name }) // Dee was on a jumper but missing from the list
        assertEquals(listOf(Stance.HEAD_DOWN, Stance.HEAD_DOWN, Stance.BELLY), j.slots.map { it.stance })
        assertEquals(0xFFF44336.toInt(), j.slots[0].color)
        assertEquals("Ana", j.person(j.slots[0].personId)!!.name); assertNull(j.slots[2].personId)
        assertEquals("Otter", j.aircraft.single().name); assertEquals(21, j.aircraft.single().capacity); assertEquals(8, j.aircraft.single().floaters)
        assertEquals(listOf<Int?>(7, null, null), j.slots.map { it.seat }) // two jumpers claimed seat 7; only one keeps it
        assertEquals(listOf(1, 1, null), j.slots.map { it.aircraftId })
        val p = j.points[0].pose(1)!!
        assertEquals(0.05, p.x, 1e-9); assertEquals(1.0, p.y, 1e-9); assertEquals(-0.4, p.heading, 1e-9)
        assertEquals(-2.0, j.points[0].pose(3)!!.y, 1e-9)
        assertEquals("Inter", j.points[1].name); assertNull(j.tunnelFt)
        assertTrue(got.notes.any { "somethingNew" in it })
        // Jumper 2 is head-down in the first point and belly in the second: the second point remembers that.
        assertNull(j.points[0].pose(2)!!.stance); assertEquals(Stance.BELLY, j.points[1].pose(2)!!.stance)
        assertEquals(Stance.BELLY, j.stanceOf(j.points[1].pose(2)!!)); assertEquals(Stance.HEAD_DOWN, j.stanceOf(j.points[0].pose(2)!!))
        assertTrue(runCatching { DesignerFile.decode("""{"docVersion":2,"jumpers":[],"points":[]}""") }.isFailure)
    }

    @Test
    fun ourJumpsAreWrittenAsDesignerFilesAndComeBackTheSame() {
        var j = Ops.addPoint(Ops.addBlock(Jump(name = "Head-down 6", tunnelFt = 16.0, flying = Flying.HEAD_DOWN), Block.STAR, 6, Vec.ZERO, Flying.HEAD_DOWN).first, 0)
        j = Ops.rotate(j, 1, j.slots.map { it.id }.toSet(), 40.0)
        j = Manifest.setRoster(j, "Ana\nBo")
        j = Manifest.assignPerson(Manifest.assignPerson(j, 1, 1), 4, 2)
        j = Seating.autoSeat(Manifest.assignAircraft(Manifest.addAircraft(j, "Otter", 22), setOf(1, 2, 3), 1), 1)
        j = Manifest.updateAircraft(j, j.aircraft[0].copy(floaters = 5))
        val text = DesignerFile.encode(j, Random(5))
        assertTrue(DesignerFile.looksLike(text))
        assertTrue("\"stance\": \"headDown\"" in text); assertTrue("\"docVersion\": 2" in text)
        assertTrue(DesignerFile.unconfirmed(j).isEmpty())
        assertEquals(setOf(Stance.BELLY), DesignerFile.unconfirmed(Ops.addBlock(Jump(), Block.STAR, 4).first))
        assertTrue("\"title\": \"Head-down 6\"" in text)
        assertEquals("Head-down 6", DesignerFile.decode(text, "ignored").jump.name) // the title in the file wins

        val back = DesignerFile.decode(text, j.name).jump
        assertEquals(j.slots.map { Triple(it.color, it.stance, it.personId) }, back.slots.map { Triple(it.color, it.stance, it.personId) })
        assertEquals(j.slots.map { it.aircraftId to it.seat }, back.slots.map { it.aircraftId to it.seat })
        assertEquals(j.roster, back.roster); assertEquals(16.0, back.tunnelFt); assertEquals(Flying.HEAD_DOWN, back.flying)
        assertEquals(5, back.aircraft.single().floaters)
        assertEquals(5, JumpLink.decode(JumpLink.encode(j)).aircraft.single().floaters)
        for ((a, b) in j.points.flatMap { it.poses }.zip(back.points.flatMap { it.poses })) {
            assertEquals(a.x, b.x, 1e-9); assertEquals(a.y, b.y, 1e-9); assertEquals(a.heading, b.heading, 1e-9)
        }
    }

    @Test
    fun horizontalFlyingBuildsSlotFormationsForWingsuitsAndCanopies() {
        assertTrue(Flying.WINGSUIT.horizontal && Flying.CANOPY.horizontal && Flying.XRW.horizontal); assertFalse(Flying.MIXED.horizontal)
        fun group(block: Block, n: Int, flying: Flying) = Ops.addBlock(Jump(flying = flying), block, n, Vec.ZERO, flying).first
        for (flying in listOf(Flying.WINGSUIT, Flying.CANOPY, Flying.XRW)) for (block in Block.entries.filter { it.horizontal }) for (n in listOf(4, 6, 9, 10)) {
            val j = group(block, n, flying)
            assertEquals(n, j.slots.size, "$flying $block $n")
            val poses = j.points[0].poses
            assertTrue(poses.all { it.heading == 0.0 }) // everyone flies the same way
            for (a in poses) for (b in poses) if (a.slotId < b.slotId) assertTrue((Body.pos(a) - Body.pos(b)).len() > 2.0, "$flying $block $n: ${a.slotId} and ${b.slotId} share a slot")
        }
        assertTrue(group(Block.VEE, 5, Flying.WINGSUIT).slots.all { it.stance == Stance.WINGSUIT })
        assertTrue(group(Block.STACK, 4, Flying.CANOPY).slots.all { it.stance == Stance.CRW })
        assertEquals(listOf(Stance.CANOPY_TOP, Stance.WINGSUIT, Stance.WINGSUIT, Stance.CANOPY_TOP), group(Block.ABREAST, 4, Flying.XRW).slots.map { it.stance })

        // A vee has one leader in front and the others fanned out behind, alternating sides.
        val vee = group(Block.VEE, 5, Flying.WINGSUIT).points[0].poses
        assertTrue(vee.drop(1).all { it.y > vee[0].y }); assertEquals(0.0, vee.sumOf { it.x }, 1e-9)
        // A stack is one above another; a 4-way canopy diamond is 1-2-1.
        assertTrue(group(Block.STACK, 4, Flying.CANOPY).points[0].poses.all { it.x == 0.0 })
        assertEquals(listOf(1, 2, 1), group(Block.FLOCK_DIAMOND, 4, Flying.CANOPY).points[0].poses.groupBy { it.y }.toSortedMap().values.map { it.size })
        assertEquals(listOf(1, 2, 3, 2, 1), group(Block.FLOCK_DIAMOND, 9, Flying.WINGSUIT).points[0].poses.groupBy { it.y }.toSortedMap().values.map { it.size })
        assertEquals(listOf(1, 2, 3), group(Block.WEDGE, 6, Flying.CANOPY).points[0].poses.groupBy { it.y }.toSortedMap().values.map { it.size })

        // Links and files carry the new kinds of flying.
        val x = group(Block.ABREAST, 4, Flying.XRW)
        assertEquals(x.slots.map { it.stance }, JumpLink.decode(JumpLink.encode(x)).slots.map { it.stance })
        assertEquals(Flying.XRW, JumpLink.decode(JumpLink.encode(x)).flying)
        assertEquals(x, JumpFile.decode(JumpFile.encode(x)))
    }

    @Test
    fun bodyPositionsCanChangeFromPointToPoint() {
        var j = Ops.addPoint(Ops.addBlock(Jump(flying = Flying.MIXED), Block.STAR, 2, Vec.ZERO, Flying.MIXED).first, 0)
        assertEquals(listOf(Stance.SIT, Stance.HEAD_DOWN), j.slots.map { it.stance })
        // In the second point only, jumper 1 goes onto their back.
        j = Ops.setStance(j, 1, setOf(1), Stance.BACK)
        assertEquals(Stance.SIT, j.stanceOf(j.points[0].pose(1)!!)); assertEquals(Stance.BACK, j.stanceOf(j.points[1].pose(1)!!))
        assertEquals(Stance.SIT, j.slot(1)!!.stance)
        // Half-way through the move they are still upright; past half-way they are on their back.
        assertNull(Ops.interpolate(j.points[0], j.points[1], 0.4).pose(1)!!.stance)
        assertEquals(Stance.BACK, Ops.interpolate(j.points[0], j.points[1], 0.6).pose(1)!!.stance)
        // It survives our own file, a link and a Skydive Designer file.
        assertEquals(j, JumpFile.decode(JumpFile.encode(j)))
        assertEquals(Stance.BACK, JumpLink.decode(JumpLink.encode(j)).points[1].pose(1)!!.stance)
        assertEquals(Stance.BACK, DesignerFile.decode(DesignerFile.encode(j)).jump.let { it.stanceOf(it.points[1].pose(1)!!) })
        // Setting a position for the whole jump clears the one-point exceptions.
        val all = Ops.setStance(j, null, setOf(1), Stance.HEAD_DOWN)
        assertEquals(Stance.HEAD_DOWN, all.slot(1)!!.stance); assertTrue(all.points.all { it.pose(1)!!.stance == null })
        // Setting the usual position in one point is not stored as an exception.
        assertNull(Ops.setStance(j, 0, setOf(1), Stance.SIT).points[0].pose(1)!!.stance)
    }

    @Test
    fun theSolverHandlesMixedBodyPositionsAndFootGrips() {
        // Two head-up flyers hand to hand, and a third taking a foot of a head-down flyer.
        val r = Shapes.solve("0,0,90,u 100,0,-90,u 100,120,0,d 30,150,45,u", "1h2 4f3", 60.0)
        assertTrue(r.problems.isEmpty(), r.problems.toString())
        assertEquals(listOf<Stance?>(Stance.SIT, Stance.SIT, Stance.HEAD_DOWN, Stance.SIT), r.poses.map { it.stance })
        val (j, _) = Ops.addPoses(Jump(), r.poses.map { it.copy(stance = null) }, stances = r.poses.map { it.stance!! })
        val report = Grips.report(j, j.points[0])
        assertEquals(3, report.count { it.state == HandState.GRIPPED }) // both hands of the pair, and the hand on the foot
        // Without a letter the picture leaves the body position alone.
        assertTrue(Shapes.solve("0,0,0 100,0,0", "1h2").poses.all { it.stance == null })
    }

    @Test
    fun pointsCanBeSeenFromTheSideOrFromBelow() {
        var j = Ops.addPoint(Ops.addBlock(Jump(flying = Flying.MIXED), Block.STAR, 2, Vec.ZERO, Flying.MIXED).first, 0)
        assertEquals(View.TOP, j.points[0].view)
        j = Ops.setView(j, 1, View.SIDE)
        j = Ops.setStance(j, 1, setOf(1, 2), Stance.FULL)
        assertEquals(View.SIDE, j.points[1].view); assertEquals(View.TOP, j.points[0].view)
        assertTrue(Body.flat(Stance.FULL) && Body.hasArms(Stance.FULL))
        assertEquals(j, JumpFile.decode(JumpFile.encode(j)))
        val back = JumpLink.decode(JumpLink.encode(j))
        assertEquals(View.SIDE, back.points[1].view); assertEquals(Stance.FULL, back.points[1].pose(1)!!.stance)
        // Two full-length figures, one upright and one inverted beside it, hand to hand.
        val r = Shapes.solve("0,0,0,p 70,10,180,p", "1h2", 60.0)
        assertTrue(r.problems.isEmpty(), r.problems.toString()); assertTrue(r.poses.all { it.stance == Stance.FULL })
        // An older file with no view is seen from above.
        assertEquals(View.TOP, JumpFile.decode("""{"name":"x","points":[{"poses":[]}]}""").points[0].view)
    }

    @Test
    fun bigWayBuildsTheInner40AndSectorsOfSpinesAndRibs() {
        // An 8-way base with its eight pods is the inner 40.
        val inner = BigWay.poses(base = 8, pods = true, spines = 0, ribs = 4, ribLength = 4, stance = Stance.HEAD_DOWN)
        assertEquals(40, inner.size)
        // Two spines with four ribs each is one sector of 40: ribs of 3, 4, 4 and 5 plus the four spine flyers, twice.
        assertEquals(listOf(3, 4, 4, 5), BigWay.ribSizes(4, 4))
        val sector = BigWay.plan(8, true, 2, 4, 4, Stance.HEAD_DOWN)
        assertEquals(80, sector.poses.size)
        assertEquals(80, BigWay.count(8, true, 2, 4, 4))
        assertTrue(!sector.crowded)
        // The two spines are cross partners: their first flyers dock on opposite sides of the inner formation.
        val a = Body.pos(sector.poses[40]); val b = Body.pos(sector.poses[60])
        assertTrue((a + b).len() < 0.01, "the spines should be opposite each other")
        assertTrue(a.len() > inner.maxOf { Body.pos(it).len() }, "a spine docks outside the inner formation")
        // Eight spines make the full 200-way, and nobody overlaps anybody else.
        val full = BigWay.poses(8, true, 8, 4, 4, Stance.HEAD_DOWN)
        assertEquals(200, full.size)
        assertTrue(!BigWay.plan(8, true, 8, 4, 4, Stance.HEAD_DOWN).crowded, "the record layout should fit")
        // In a pod, each flyer is within reach of the next, and the closer of the next first stinger.
        for (k in 8 until 12) assertTrue((Body.pos(inner[k]) - Body.pos(inner[k + 1])).len() in 1.0..1.8, "pod link $k")
        // Most hands that take a grip actually hold something.
        val built = BigWay.jump("Record", Flying.HEAD_DOWN, 8, true, 8, 4, 4)
        val held = Grips.report(built, built.points[0]).count { it.state == HandState.GRIPPED }
        assertTrue(held >= 190, "only $held hands are holding a grip")
        // Any number of spines and ribs can be asked for, with or without pods.
        assertEquals(6 + 5 * (3 + 1 + 2 + 3), BigWay.poses(6, false, 5, 3, 2, Stance.SIT).size)
        assertEquals(4 + 16 + 3 * (1 + 2), BigWay.jump("Test", Flying.HEAD_UP, 4, true, 3, 1, 2).slots.size)
    }

    @Test
    fun sideViewShowsLevelsAndDraggingUpRaisesAJumper() {
        val (jump, ids) = Ops.addBlock(Jump(name = "Stack", flying = Flying.MIXED), Block.STAR, 4, Vec.ZERO, Flying.MIXED)
        // Dragging up the screen (negative y) in the side view lifts the jumper and leaves the top view alone.
        val lifted = Ops.moveSide(jump, 0, setOf(ids[0]), Vec(0.5, -2.0))
        val before = jump.points[0].pose(ids[0])!!
        val after = lifted.points[0].pose(ids[0])!!
        assertEquals(2.0, after.z, 1e-9)
        assertEquals(before.x + 0.5, after.x, 1e-9)
        assertEquals(before.y, after.y, 1e-9)
        val side = Ops.sideView(lifted, lifted.points[0])
        assertEquals(View.SIDE, side.view)
        // The first flyer is head-up and was lifted 2 m; the second is head-down on the base level.
        // On one level a head-down flyer is drawn higher than a head-up one, so heads sit at chest height.
        assertEquals(-2.0 + Ops.HEAD_AT_CHEST, side.pose(ids[0])!!.y, 1e-9)
        assertEquals(-Ops.HEAD_AT_CHEST, side.pose(ids[1])!!.y, 1e-9)
        val level = Ops.sideView(jump, jump.points[0])
        val up = level.pose(ids[0])!!; val down = level.pose(ids[1])!!
        // Head of each is level with the chest (between shoulders and waist) of the other.
        assertTrue(Body.head(up, Stance.FULL).y in Body.pos(down).y..Body.shoulder(down, Stance.FULL, true).y, "head-up head at head-down chest")
        assertTrue(Body.head(down, Stance.FULL).y in Body.shoulder(up, Stance.FULL, true).y..Body.pos(up).y, "head-down head at head-up chest")
        // Mixed alternates head-up and head-down: upright, then upside down.
        assertEquals(0.0, side.pose(ids[0])!!.heading, 1e-9)
        assertEquals(180.0, side.pose(ids[1])!!.heading, 1e-9)
        assertTrue(side.poses.all { it.stance == Stance.FULL })
        // Heights survive a jump file, a link, and are blended between points.
        assertEquals(2.0, JumpFile.decode(JumpFile.encode(lifted)).points[0].pose(ids[0])!!.z, 1e-9)
        assertEquals(2.0, JumpLink.decode(JumpLink.encode(lifted)).points[0].pose(ids[0])!!.z, 1e-9)
        assertEquals(1.0, Ops.interpolate(jump.points[0], lifted.points[0], 0.5).pose(ids[0])!!.z, 1e-9)
    }

    @Test
    fun choosingAPlanePutsEveryoneInASeatAsTheFirstFrame() {
        val (base, _) = Ops.addBlock(Jump(name = "Load"), Block.STAR, 6)
        val plane = Aircraft(1, "Caravan", capacity = 4, abreast = 2)
        val boarded = Boarding.apply(base.copy(aircraft = listOf(plane)))
        assertEquals(2, boarded.points.size)
        assertTrue(boarded.points[0].plane)
        assertEquals(Boarding.NAME, boarded.points[0].name)
        assertEquals(base.points[0].poses, boarded.points[1].poses)
        // Four fit: each has a seat of their own inside the cabin. Two wait outside.
        val seated = boarded.slots.filter { it.seat != null }
        assertEquals(4, seated.size)
        assertEquals(4, seated.map { it.seat }.toSet().size)
        val cabin = Boarding.cabins(boarded).single()
        for (s in boarded.slots) {
            val p = Body.pos(boarded.points[0].pose(s.id)!!)
            val inside = p.x > cabin.corner.x && p.x < cabin.corner.x + cabin.width && p.y > cabin.corner.y && p.y < cabin.corner.y + cabin.length
            assertEquals(s.seat != null, inside, "slot ${s.id}")
        }
        // Doing it again changes nothing, the frame survives a link, and removing the plane removes the frame.
        assertEquals(boarded, Boarding.apply(boarded))
        assertTrue(JumpLink.decode(JumpLink.encode(boarded)).points[0].plane)
        assertEquals(1, Boarding.apply(boarded.copy(aircraft = emptyList())).points.size)
    }

    @Test
    fun stackedFlocksAreWallsSeenFromBehind() {
        val poses = Ops.stackPoses(39)
        assertEquals(39, poses.size)
        assertTrue(poses.map { it.z }.toSet().size >= 6, "a 39-way should have several levels")
        val (jump, _) = Ops.addPoses(Jump(name = "Stack", flying = Flying.WINGSUIT), poses, Stance.WINGSUIT)
        val behind = Ops.sideView(jump, jump.points[0])
        // From behind everyone keeps the wingsuit shape, and nobody hides anybody else.
        assertTrue(behind.poses.all { it.stance == Stance.WINGSUIT })
        for (a in behind.poses.indices) for (b in a + 1 until behind.poses.size) {
            assertTrue((Body.pos(behind.poses[a]) - Body.pos(behind.poses[b])).len() > 2.0)
        }
    }

    @Test
    fun handsThatHoldEachOtherStillMeetInTheSideView() {
        val (jump, _) = Ops.addBlock(Jump(name = "Mixed", flying = Flying.MIXED), Block.STAR, 4, Vec.ZERO, Flying.MIXED)
        assertTrue(Grips.partners(jump, jump.points[0]).isNotEmpty(), "the star should start with its grips closed")
        val side = Ops.sideView(jump, jump.points[0])
        val report = Grips.report(jump, side)
        // Every grip in the formation shows as a held hand from the side: no hand is left hanging in the air.
        val held = report.count { it.state == HandState.GRIPPED }
        assertTrue(held >= 6, "only $held of 8 hands meet in the side view")
    }

    @Test
    fun movingAJumperAwayLetsGoAndMovingBackTakesTheGripsAgain() {
        val (jump, ids) = Ops.addBlock(Jump(name = "Star"), Block.STAR, 4)
        fun gripped(j: Jump) = Grips.report(j, j.points[0]).count { it.state == HandState.GRIPPED }
        assertEquals(8, gripped(jump))
        val one = setOf(ids[0])
        // Fly one jumper well away: their hands and the two hands that held them relax; the other grips stay.
        val away = Ops.move(jump, 0, one, Vec(0.0, -3.0))
        val apart = away.copy(points = listOf(Grips.settle(away, jump.points[0], away.points[0], one)))
        assertEquals(4, gripped(apart))
        val loose = apart.points[0].pose(ids[0])!!
        assertEquals(1.0, loose.leftArm, 1e-9); assertEquals(45.0, loose.leftAngle, 1e-9)
        // Fly them back: all eight hands hold again, without anyone pressing "take grips".
        val back = Ops.move(apart, 0, one, Vec(0.0, 3.0))
        val closed = back.copy(points = listOf(Grips.settle(back, apart.points[0], back.points[0], one)))
        assertEquals(8, gripped(closed))
    }

    @Test
    fun aDraggedHandStaysWithinReachAndLandsOnANearbyGrip() {
        val (jump, ids) = Ops.addBlock(Jump(name = "Pair"), Block.LINE, 2)
        val a = jump.points[0].pose(ids[0])!!
        // Pulled far beyond reach: the arm stretches only as far as an arm can.
        val far = Ops.reachHand(jump, 0, ids[0], left = false, target = Vec(a.x + 9.0, a.y), snap = false)
        val stretched = far.points[0].pose(ids[0])!!
        assertEquals(Body.MAX_ARM, stretched.rightArm, 1e-9)
        // Dropped just beside the other jumper's shoulder: it lands on it.
        val b = jump.points[0].pose(ids[1])!!
        val shoulder = Body.shoulder(b, Stance.BELLY, true)
        val near = Ops.reachHand(jump, 0, ids[0], left = false, target = shoulder + Vec(0.1, 0.05), snap = true)
        val hand = Body.hand(near.points[0].pose(ids[0])!!, Stance.BELLY, false)
        assertTrue((hand - shoulder).len() < 1e-6, "the hand should land on the shoulder")
    }

    @Test
    fun aJumperTurnsTheWayTheNextPointAsks() {
        val start = Point(poses = listOf(Pose(1, 0.0, 0.0, heading = 0.0)))
        fun end(turn: Int, heading: Double = 90.0) = Point(poses = listOf(Pose(1, 0.0, 0.0, heading = heading, turn = turn)))
        // A quarter turn to the right: the shorter way and clockwise agree; anticlockwise goes the long way round.
        assertEquals(45.0, Ops.interpolate(start, end(0), 0.5).poses[0].heading, 1e-9)
        assertEquals(45.0, Ops.interpolate(start, end(1), 0.5).poses[0].heading, 1e-9)
        assertEquals(-135.0, Ops.interpolate(start, end(-1), 0.5).poses[0].heading, 1e-9)
        // Facing the same way at both ends: no turn the shorter way, a full circle if a direction is asked for.
        assertEquals(0.0, Ops.interpolate(start, end(0, 0.0), 0.5).poses[0].heading, 1e-9)
        assertEquals(180.0, kotlin.math.abs(Ops.interpolate(start, end(1, 0.0), 0.5).poses[0].heading), 1e-9)
        // Everyone still arrives exactly on the next point.
        assertEquals(90.0, Ops.interpolate(start, end(-1), 1.0).poses[0].heading, 1e-9)
    }

    @Test
    fun aPieceTurnsAboutItsOwnMiddleAndKeepsItsShape() {
        // Two jumpers side by side swap ends while their pair moves 4 m to the right: a half turn of the piece.
        val a = Point(poses = listOf(Pose(1, -1.0, 0.0, heading = 0.0), Pose(2, 1.0, 0.0, heading = 0.0)))
        val moved = listOf(Pose(1, 5.0, 0.0, heading = 180.0), Pose(2, 3.0, 0.0, heading = 180.0))
        val loose = Point(poses = moved)
        val piece = Point(poses = moved, pieces = listOf(Piece(listOf(1, 2), turn = 1)))
        fun gap(p: Point) = (Body.pos(p.poses[0]) - Body.pos(p.poses[1])).len()
        // Flying separately, they pass through each other half-way. As a piece, they stay 2 m apart all the way.
        assertTrue(gap(Ops.interpolate(a, loose, 0.5)) < 0.01)
        for (t in listOf(0.25, 0.5, 0.75)) assertEquals(2.0, gap(Ops.interpolate(a, piece, t)), 1e-9)
        // Half-way, the piece's middle is half-way and it has made a quarter turn clockwise.
        val half = Ops.interpolate(a, piece, 0.5)
        assertEquals(2.0, (half.poses[0].x + half.poses[1].x) / 2, 1e-9)
        assertEquals(90.0, half.poses[0].heading, 1e-9)
        assertEquals(-1.0, half.poses[0].y, 1e-9)   // jumper 1 swings round the top of the picture
        // The other way round, jumper 1 swings round the bottom instead. Both arrive exactly on the point.
        val other = Ops.interpolate(a, piece.copy(pieces = listOf(Piece(listOf(1, 2), turn = -1))), 0.5)
        assertEquals(1.0, other.poses[0].y, 1e-9)
        assertEquals(moved, Ops.interpolate(a, piece, 1.0).poses.map { it.copy(heading = it.heading) })
        // Pieces and turn directions survive a jump file and a link, and deleting a jumper tidies the piece away.
        val jump = Jump(name = "Block", slots = listOf(Slot(1, 0, Stance.BELLY), Slot(2, 0, Stance.BELLY)), points = listOf(a, piece))
        assertEquals(piece.pieces, JumpFile.decode(JumpFile.encode(jump)).points[1].pieces)
        assertEquals(piece.pieces, JumpLink.decode(JumpLink.encode(jump)).points[1].pieces)
        assertEquals(1, JumpLink.decode(JumpLink.encode(Ops.setTurn(jump, 0, setOf(1), -1))).points[0].poses[0].turn * -1)
        assertTrue(Ops.removeSlots(jump, setOf(2)).points[1].pieces.isEmpty())
        assertEquals(1, Ops.turnOf(piece, setOf(1, 2)))
        assertTrue(Ops.splitPieces(jump, 1, setOf(1)).points[1].pieces.isEmpty())
        assertEquals(listOf(Piece(listOf(1, 2))), Ops.makePiece(Ops.splitPieces(jump, 1, setOf(1)), 1, setOf(2, 1)).points[1].pieces)
    }
}
