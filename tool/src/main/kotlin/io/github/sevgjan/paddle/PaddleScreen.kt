package io.github.sevgjan.paddle

import android.media.AudioAttributes
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.InitialScreen
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.audio.DefaultLightAudio
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightBottomBar
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor

class PaddleViewModel(private val store: DataStore<Preferences>, private val mixer: Mixer) : LightViewModel<Unit>() {
    val game = Game(seed = System.currentTimeMillis())
    val frame = mutableLongStateOf(0L)
    val hud = MutableStateFlow(Hud())
    private var lastNanos = 0L
    private var pending = 0L
    private val sounds = HashMap<Game.Sound, FloatArray>()

    data class Hud(val lives: Int = 3, val score: Int = 0, val board: Int = 0, val state: Game.State = Game.State.Serve, val best: Int = 0)

    init {
        viewModelScope.launch { hud.value = hud.value.copy(best = store.data.first()[BEST] ?: 0) }
        viewModelScope.launch(Dispatchers.Default) {
            val r = mixer.rate
            fun sq(f: Double, s: Double) = Synth.tone(r, f, s, Synth.Shape.Square, level = 0.16)
            fun seq(vararg n: Pair<Double, Double>) = n.map { (f, s) -> sq(f, s) }.reduce { a, b -> a + b }
            sounds[Game.Sound.Wall] = sq(330.0, 0.025)
            sounds[Game.Sound.Paddle] = sq(523.3, 0.04)
            sounds[Game.Sound.Brick] = sq(784.0, 0.05)
            sounds[Game.Sound.Crack] = sq(622.3, 0.03)
            sounds[Game.Sound.Lose] = seq(392.0 to 0.12, 330.0 to 0.12, 262.0 to 0.25)
            sounds[Game.Sound.Clear] = seq(523.3 to 0.08, 659.3 to 0.08, 784.0 to 0.08, 1046.5 to 0.2)
            sounds[Game.Sound.Won] = seq(523.3 to 0.1, 659.3 to 0.1, 784.0 to 0.1, 1046.5 to 0.1, 784.0 to 0.1, 1046.5 to 0.35)
            sounds[Game.Sound.Over] = seq(330.0 to 0.15, 294.0 to 0.15, 262.0 to 0.15, 196.0 to 0.4)
        }
    }

    val paused = MutableStateFlow(false)

    fun togglePause() {
        if (game.state == Game.State.Play || game.state == Game.State.Serve) paused.value = !paused.value
    }

    fun onFrame(nanos: Long) {
        if (paused.value) { lastNanos = nanos; pending = 0; frame.longValue = nanos; return }
        if (lastNanos == 0L) { lastNanos = nanos; return }
        pending += (nanos - lastNanos).coerceIn(0, 100_000_000)
        lastNanos = nanos
        var steps = 0
        while (pending >= TICK && steps < 4) {
            game.tick().forEach { s -> sounds[s]?.let { mixer.play(it) } }
            pending -= TICK; steps++
        }
        if (steps == 4) pending = 0
        frame.longValue = nanos
        val h = Hud(game.lives.coerceAtLeast(0), game.score, game.board, game.state, maxOf(hud.value.best, game.score))
        if (h != hud.value) {
            if (h.best > hud.value.best && (h.state == Game.State.Over || h.state == Game.State.Won)) viewModelScope.launch { store.edit { it[BEST] = h.best } }
            hud.value = h
        }
    }

    fun resetClock() { lastNanos = 0L; pending = 0L }
    fun serve() { if (paused.value) paused.value = false else game.serve() }
    fun shift(dx: Float) { if (!paused.value) game.shift(dx) }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val t = WheelKeys.turn(keyCode)
        when {
            t != 0 -> if (!paused.value) game.nudge(t)
            keyCode == KeyEvent.KEYCODE_VOLUME_UP -> game.nudge(1)
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN -> game.nudge(-1)
            WheelKeys.isPress(keyCode) || keyCode == KeyEvent.KEYCODE_CAMERA || keyCode == KeyEvent.KEYCODE_FOCUS -> if (event.repeatCount == 0) serve()
            else -> return false
        }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        WheelKeys.isWheel(keyCode) || keyCode in setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_CAMERA, KeyEvent.KEYCODE_FOCUS)

    override fun onCleared() { mixer.release(); super.onCleared() }

    private companion object {
        val BEST = intPreferencesKey("best")
        const val TICK = 1_000_000_000L / 60
    }
}

@InitialScreen
class PaddleScreen(private val sealed: SealedLightActivity) : LightScreen<Unit, PaddleViewModel>(sealed) {
    override val viewModelClass: Class<PaddleViewModel> get() = PaddleViewModel::class.java
    override fun createViewModel(): PaddleViewModel {
        val rate = DefaultLightAudio(sealed).capabilities.sampleRate.takeIf { it > 0 } ?: 44_100
        return PaddleViewModel(lightContext.dataStore, Mixer(rate, AudioAttributes.USAGE_ASSISTANCE_SONIFICATION, "paddle-audio"))
    }

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val hud by viewModel.hud.collectAsState()
        val paused by viewModel.paused.collectAsState()
        LaunchedEffect(Unit) {
            viewModel.resetClock()
            while (true) withFrameNanos(viewModel::onFrame)
        }
        LightTheme(colors = themeColors) {
            Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
                LightTopBar(
                    leftButton = LightBarButton.Text(text = "●".repeat(hud.lives) + "○".repeat((3 - hud.lives).coerceAtLeast(0)), onClick = null),
                    center = LightTopBarCenter.Text("Paddle"),
                    rightButton = LightBarButton.Text(text = hud.score.toString().padStart(5, '0'), onClick = null),
                )
                Box(
                    Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
                        // Anywhere on the screen works as a trackpad: the paddle follows how far the finger
                        // moves, not where it is, so it can slide below the field without hiding the paddle.
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            var moved = 0f
                            val scale = size.width / Game.W.toFloat()
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                val d = ch.positionChange()
                                moved += abs(d.x) + abs(d.y)
                                if (moved > viewConfiguration.touchSlop) viewModel.shift(d.x / scale * 1.5f)
                                ch.consume()
                                if (!ch.pressed) break
                            }
                            if (moved <= viewConfiguration.touchSlop) viewModel.serve()
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Field(viewModel)
                    val msg = when {
                        paused -> "paused"
                        hud.state == Game.State.Serve -> if (hud.score == 0 && hud.board == 0) "slide anywhere to move, tap to serve" else null
                        hud.state == Game.State.Won -> "all five boards. score ${hud.score}, best ${hud.best}"
                        hud.state == Game.State.Over -> "game over. best ${hud.best}"
                        else -> null
                    }
                    if (msg != null) LightText(text = msg, variant = LightTextVariant.Fine, lighten = true, modifier = Modifier.align(Alignment.Center))
                }
                LightBottomBar(
                    listOf(
                        LightBarButton.Text(text = "${minOf(hud.board + 1, Game.BOARDS)} OF ${Game.BOARDS}", onClick = null),
                        LightBarButton.LightIcon(icon = if (paused) LightIcons.PLAY else LightIcons.PAUSE, onClick = viewModel::togglePause),
                        LightBarButton.Text(text = if (hud.state == Game.State.Over || hud.state == Game.State.Won) "AGAIN" else "SERVE", onClick = { viewModel.serve() }),
                    ),
                )
            }
        }
    }
}

/** The 1-bit field, scaled by a whole number so pixels stay crisp, with a faint LCD grid like Spacer. */
@Composable
private fun Field(vm: PaddleViewModel) {
    val g = vm.game
    val bitmap = remember { createBitmap(Game.W, Game.H) }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val argb = remember { IntArray(Game.W * Game.H) }
    val lit = Color.White.toArgb()
    val unlit = Color.Black.toArgb()
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(Game.W / Game.H.toFloat()),
    ) {
        vm.frame.longValue
        argb.fill(unlit)
        fun px(x: Int, y: Int) { if (x in 0 until Game.W && y in 0 until Game.H) argb[y * Game.W + x] = lit }
        for (b in g.bricks) for (yy in 0 until Game.BRICK_H) for (xx in 0 until Game.BRICK_W) {
            val edge = yy == 0 || yy == Game.BRICK_H - 1 || xx == 0 || xx == Game.BRICK_W - 1
            if (b.hp == 1 || edge || (xx + yy) % 2 == 0) px(b.x + xx, b.y + yy)
        }
        val p = g.paddleX.toInt()
        for (xx in 0 until Game.PADDLE_W) { px(p + xx, Game.PADDLE_Y); px(p + xx, Game.PADDLE_Y + 1) }
        if (g.state != Game.State.Over && g.state != Game.State.Won) {
            val bx = g.ballX.toInt(); val by = g.ballY.toInt()
            for (yy in 0 until Game.BALL) for (xx in 0 until Game.BALL) px(bx + xx, by + yy)
        }
        bitmap.setPixels(argb, 0, Game.W, 0, 0, Game.W, Game.H)
        val scale = floor(size.width / Game.W).toInt().coerceAtLeast(1)
        val w = scale * Game.W
        val h = scale * Game.H
        val ox = ((size.width - w) / 2).toInt()
        val oy = ((size.height - h) / 2).toInt()
        drawImage(image, IntOffset.Zero, IntSize(Game.W, Game.H), IntOffset(ox, oy), IntSize(w, h), filterQuality = FilterQuality.None)
        // Gaps between pixels so lit shapes keep the dot-matrix look, the walls are left unmarked.
        if (scale >= 4) {
            val grid = Path()
            for (x in 1 until Game.W) grid.addRect(Rect((ox + x * scale - 1).toFloat(), oy.toFloat(), (ox + x * scale).toFloat(), (oy + h).toFloat()))
            for (y in 1 until Game.H) grid.addRect(Rect(ox.toFloat(), (oy + y * scale - 1).toFloat(), (ox + w).toFloat(), (oy + y * scale).toFloat()))
            drawPath(grid, Color.Black)
        }
    }
}
