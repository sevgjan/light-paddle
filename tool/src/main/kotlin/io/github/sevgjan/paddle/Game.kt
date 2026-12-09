package io.github.sevgjan.paddle

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * A one-bit brick game on a [W] x [H] pixel field, simulated in fixed 60 Hz ticks.
 * Pure Kotlin, so the tests can play whole games without a screen.
 */
class Game(private val seed: Long = 1) {
    enum class State { Serve, Play, Won, Over }
    enum class Sound { Wall, Paddle, Brick, Crack, Lose, Clear, Won, Over }

    class Brick(val x: Int, val y: Int, var hp: Int)

    var state = State.Serve; private set
    var board = 0; private set
    var lives = 3; private set
    var score = 0; private set
    val bricks = ArrayList<Brick>()
    var paddleX = (W - PADDLE_W) / 2f; private set
    var target = paddleX
    var ballX = 0f; private set
    var ballY = 0f; private set
    private var vx = 0f
    private var vy = 0f
    private var serveCount = 0

    init { build() }

    fun nudge(d: Int) { target = (target + d * STEP).coerceIn(0f, (W - PADDLE_W).toFloat()) }
    /** Moves the paddle by [dx] field pixels, like a trackpad, so the finger needn't be on it. */
    fun shift(dx: Float) { target = (target + dx).coerceIn(0f, (W - PADDLE_W).toFloat()) }
    fun aim(centreX: Float) { target = (centreX - PADDLE_W / 2f).coerceIn(0f, (W - PADDLE_W).toFloat()) }

    /** Serve the ball, or start a new game when it's over. */
    fun serve(): Boolean {
        when (state) {
            State.Serve -> {
                serveCount++
                vx = if ((seed + serveCount) % 2 == 0L) SPEED * 0.55f else -SPEED * 0.55f
                vy = -sqrt(SPEED * SPEED - vx * vx)
                state = State.Play
                return true
            }
            State.Won, State.Over -> { restart(); return true }
            State.Play -> return false
        }
    }

    fun restart() { board = 0; lives = 3; score = 0; build(); state = State.Serve }

    /** One 60 Hz tick. Returns the sounds it made. */
    fun tick(): List<Sound> {
        val out = ArrayList<Sound>(2)
        paddleX += (target - paddleX) * 0.45f
        if (abs(target - paddleX) < 0.05f) paddleX = target
        if (state != State.Play) {
            if (state == State.Serve) { ballX = paddleX + PADDLE_W / 2f - 1; ballY = PADDLE_Y - BALL.toFloat() }
            return out
        }
        ballX += vx; ballY += vy
        if (ballX < 0) { ballX = 0f; vx = abs(vx); out += Sound.Wall }
        if (ballX > W - BALL) { ballX = (W - BALL).toFloat(); vx = -abs(vx); out += Sound.Wall }
        if (ballY < TOP) { ballY = TOP.toFloat(); vy = abs(vy); out += Sound.Wall }
        if (vy > 0 && ballY + BALL >= PADDLE_Y && ballY + BALL <= PADDLE_Y + 2 && ballX + BALL >= paddleX && ballX <= paddleX + PADDLE_W) {
            val hit = ((ballX + BALL / 2f) - (paddleX + PADDLE_W / 2f)) / (PADDLE_W / 2f)
            vx = (hit.coerceIn(-1f, 1f) * SPEED * 0.8f).let { if (abs(it) < 0.12f) 0.12f * (if (it < 0) -1 else 1) else it }
            vy = -sqrt((SPEED * SPEED - vx * vx).coerceAtLeast(0.1f))
            out += Sound.Paddle
        }
        val b = bricks.firstOrNull { ballX + BALL > it.x && ballX < it.x + BRICK_W && ballY + BALL > it.y && ballY < it.y + BRICK_H }
        if (b != null) {
            b.hp--
            vy = -vy
            score += 10
            out += if (b.hp > 0) Sound.Crack else Sound.Brick
            if (b.hp <= 0) bricks.remove(b)
            if (bricks.isEmpty()) {
                board++
                if (board >= BOARDS) { state = State.Won; out += Sound.Won } else { build(); state = State.Serve; out += Sound.Clear }
            }
        }
        if (ballY > H) {
            lives--
            out += if (lives < 0) Sound.Over else Sound.Lose
            state = if (lives < 0) State.Over else State.Serve
        }
        return out
    }

    private fun build() {
        bricks.clear()
        for (r in 0 until ROWS) for (c in 0 until COLS) {
            val hp = layout(board, r, c)
            if (hp > 0) bricks += Brick(1 + c * (BRICK_W + 1), TOP + 4 + r * (BRICK_H + 1), hp)
        }
    }

    companion object {
        const val W = 90
        const val H = 76
        const val TOP = 2
        const val COLS = 9
        const val ROWS = 6
        const val BRICK_W = 9
        const val BRICK_H = 3
        const val PADDLE_W = 14
        const val PADDLE_Y = H - 6
        const val BALL = 2
        const val SPEED = 1.05f
        const val STEP = 5f
        const val BOARDS = 5

        /** Five original boards; 2 marks a brick that takes two hits. */
        fun layout(board: Int, r: Int, c: Int): Int = when (board) {
            0 -> if (r < 2) 2 else 1
            1 -> if ((r + c) % 2 == 0) 1 else if (r % 3 == 0) 2 else 0
            2 -> if (abs(c - 4) + abs(r - 2) <= 4) (if (r == 2) 2 else 1) else 0
            3 -> if (c % 2 == 0) 2 else if (r % 2 == 0) 1 else 0
            else -> if (r == 0 || r == ROWS - 1 || c == 0 || c == COLS - 1) 2 else if (r in 2..3 && c in 3..5) 1 else 0
        }
    }
}
