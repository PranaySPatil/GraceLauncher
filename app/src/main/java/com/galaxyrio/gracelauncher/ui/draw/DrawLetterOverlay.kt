package com.galaxyrio.gracelauncher.ui.draw

import android.content.pm.ApplicationInfo
import android.os.Build
import android.util.Log
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.galaxyrio.gracelauncher.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animate

/** Time to wait after a lift for the next stroke of E, F, T, H, K, X before recognising. */
internal const val StrokeGapMs = 350L
/** Idle time in draw mode before it closes by itself. */
internal const val IdleExitMs = 3000L
/** Recognition slower than this shows a spinner. */
internal const val SpinnerAfterMs = 800L
/** How long a debug build keeps the recogniser readout on screen after a jump. */
private const val DebugReadoutMs = 900L

/** True unless the system animator scale is 0 (Remove animations / reduce motion). */
@Composable
internal fun rememberAnimationsEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    // Read when draw mode starts is enough: the setting cannot change while a touch is down.
    return remember { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
}

/**
 * Blur the screen behind draw mode, for the content layer's own graphicsLayer block. API 31+ uses a
 * RenderEffect, so there is no recomposition and no extra layer. Older devices only get the scrim.
 */
fun GraphicsLayerScope.applyBlur(progress: Float) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && progress > 0f) {
        val radius = 18.dp.toPx() * progress
        renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
    } else if (renderEffect != null) renderEffect = null
}

/**
 * Full-screen draw mode: scrim, prompt, live stroke, multistroke wait and recognition.
 * Put it above the blurred content, not inside it.
 *
 * [sections] are the list's headings. A recognised letter is passed to [onJump] only after
 * [resolveJumpLetter] has moved it to a section that exists.
 */
@Composable
fun DrawLetterOverlay(
    controller: DrawLetterController,
    sections: List<String>,
    onJump: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val animations = rememberAnimationsEnabled()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val accent = MaterialTheme.colorScheme.primary
    val currentSections by rememberUpdatedState(sections)
    val currentOnJump by rememberUpdatedState(onJump)
    var origin by remember { mutableStateOf(Offset.Zero) }
    val minSizePx = with(density) { 40.dp.toPx() }
    val strokeWidthPx = with(density) { 10.dp.toPx() }

    BackHandler(enabled = controller.active) { controller.end() }

    LaunchedEffect(controller.active) {
        val target = if (controller.active) 1f else 0f
        if (!animations) controller.progress = target
        else animate(controller.progress, target, animationSpec = tween(if (controller.active) 220 else 170)) { value, _ ->
            controller.progress = value
        }
    }

    // Leave after ~3 s without a touch, a move or a result.
    LaunchedEffect(controller.active) {
        if (!controller.active) return@LaunchedEffect
        while (true) {
            delay(250)
            if (SystemClock.uptimeMillis() - controller.lastActivity >= IdleExitMs) {
                controller.end()
                return@LaunchedEffect
            }
        }
    }

    val debug = remember { context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }
    val recognizer = remember { DrawRecognizer(MlKitInkReader, { HandwritingModel.ready }) }
    var busy by remember { mutableStateOf(false) }

    var readout by remember { mutableStateOf("") }
    LaunchedEffect(controller.fingerDown) { if (controller.fingerDown) readout = "" }

    // After each lift, wait for another stroke. A new touch (fingerDown changes) or leaving draw mode cancels
    // the wait and any recognition still running.
    LaunchedEffect(controller.liftCount, controller.fingerDown, controller.active) {
        busy = false
        if (controller.liftCount == 0 || !controller.active || controller.fingerDown) return@LaunchedEffect
        delay(StrokeGapMs)
        val drawn = controller.inkStrokes()
        if (drawn.isEmpty()) return@LaunchedEffect
        // Past ~800 ms show a spinner, and keep draw mode open while it works.
        val spinner = launch {
            delay(SpinnerAfterMs)
            busy = true
            while (true) { controller.keepAlive(); delay(500) }
        }
        val started = SystemClock.elapsedRealtime()
        val result = try {
            recognizer.recognize(drawn, minSizePx)
        } finally {
            spinner.cancel()
            busy = false
        }
        Log.d("DrawToJump", "${result.readout} [${SystemClock.elapsedRealtime() - started} ms total]")
        if (debug) readout = result.readout
        val letter = result.letter
        if (letter != null) {
            val target = resolveJumpLetter(letter, currentSections)
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (target != null) currentOnJump(target)
            // In a debug build keep the readout on screen for a moment.
            if (debug) { controller.keepAlive(); delay(DebugReadoutMs) }
            controller.end(jumped = target != null)
        } else controller.retry()
    }
    var nudging by remember { mutableStateOf(false) }
    LaunchedEffect(controller.retryCount) {
        if (controller.retryCount == 0) return@LaunchedEffect
        nudging = true
        delay(1200)
        nudging = false
    }
    val showPrompt by remember { derivedStateOf { controller.active && (!controller.hasInk || nudging) } }
    val promptAlpha by animateFloatAsState(if (showPrompt) 1f else 0f,
        if (animations) tween(160) else snap(), label = "drawPrompt")

    if (!controller.active && controller.progress <= 0f) return
    // Android 12+ blurs the content under this layer, so a lighter scrim is enough there.
    val scrim = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.45f else 0.78f
    Box(
        modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .then(if (controller.active) Modifier.pointerInput(Unit) {
                // A touch that starts after the prompt is up. The long-press touch is fed by the rail.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    controller.down(down.position + origin)
                    down.consume()
                    var change = down
                    while (change.pressed) {
                        val event = awaitPointerEvent()
                        change = event.changes.firstOrNull { it.id == down.id } ?: break
                        controller.move(change.position + origin)
                        change.consume()
                    }
                    controller.up()
                }
            } else Modifier),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color.Black.copy(alpha = scrim * controller.progress))
            val path = Path()
            fun add(points: List<Offset>) {
                if (points.size < 2) return
                path.moveTo(points[0].x - origin.x, points[0].y - origin.y)
                for (i in 1 until points.size) path.lineTo(points[i].x - origin.x, points[i].y - origin.y)
            }
            controller.strokes.forEach(::add)
            add(controller.current)
            drawPath(path, accent, style = Stroke(strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Text(
            text = stringResource(if (nudging) R.string.draw_letter_retry else R.string.draw_letter_prompt),
            modifier = Modifier.align(Alignment.Center).graphicsLayer { alpha = promptAlpha * controller.progress },
            color = Color.White,
            style = MaterialTheme.typography.headlineMedium,
        )
        if (busy) CircularProgressIndicator(Modifier.align(Alignment.Center).padding(top = 96.dp).size(28.dp), color = Color.White, strokeWidth = 3.dp)
        if (debug && readout.isNotEmpty()) {
            Text(readout, Modifier.align(Alignment.Center).padding(top = 56.dp), color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
