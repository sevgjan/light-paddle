package io.github.sevgjan.paddle

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GameTest {
    @Test
    fun everyBoardHasBricks() {
        for (b in 0 until Game.BOARDS) {
            var n = 0
            for (r in 0 until Game.ROWS) for (c in 0 until Game.COLS) if (Game.layout(b, r, c) > 0) n++
            assertTrue(n >= 10, "board $b has $n bricks")
        }
    }

    @Test
    fun aBotThatFollowsTheBallClearsAllFiveBoards() {
        val g = Game(seed = 7)
        var ticks = 0
        while (g.state != Game.State.Won && g.state != Game.State.Over && ticks < 60 * 60 * 30) {
            if (g.state == Game.State.Serve) g.serve()
            g.aim(g.ballX + 1 + ((ticks / 97) % 9 - 4))
            g.tick()
            ticks++
        }
        assertEquals(Game.State.Won, g.state, "board ${g.board}, lives ${g.lives} after $ticks ticks")
        assertTrue(g.score > 0)
    }

    @Test
    fun missingTheBallCostsALifeThenTheGame() {
        val g = Game()
        repeat(4) {
            g.serve()
            g.aim(0f)
            var t = 0
            while (g.state == Game.State.Play && t < 10_000) { g.aim(if (g.ballX > 45) 0f else 80f); g.tick(); t++ }
        }
        assertEquals(Game.State.Over, g.state)
        g.serve()
        assertEquals(Game.State.Serve, g.state)
        assertEquals(3, g.lives)
    }
}
