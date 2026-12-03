package com.ggtech.ggps4

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.bachatas4.xserver.xserver.XKeycode
import kotlin.math.hypot

data class ControllerConfig(
    val enabled: Boolean = true,
    val opacity: Float = 0.78f,
    val scale: Float = 1.0f,
    val showAnalogSticks: Boolean = true,
    val hapticsEnabled: Boolean = true
)

private val PadSurface = Color(0xCC1B0A0D)
private val PadPressed = Color(0xE6D92332)
private val PadBorder = Color(0xB8E6B87D)
private val PadText = Color(0xFFF8FAFC)
private val PsTriangleColor = Color(0xFF4ADE80)
private val PsCircleColor = Color(0xFFF87171)
private val PsCrossColor = Color(0xFF60A5FA)
private val PsSquareColor = Color(0xFFF472B6)

@Composable
fun BachataOnScreenController(
    config: ControllerConfig,
    onKeyChange: (XKeycode, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeKeys = remember { mutableSetOf<XKeycode>() }

    fun dispatchKey(key: XKeycode, pressed: Boolean) {
        if (pressed) {
            if (activeKeys.add(key)) onKeyChange(key, true)
        } else {
            if (activeKeys.remove(key)) onKeyChange(key, false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeKeys.toList().forEach { onKeyChange(it, false) }
            activeKeys.clear()
        }
    }

    val s = config.scale.coerceIn(0.75f, 1.3f)
    val shoulderW = (66f * s).dp
    val shoulderH = (32f * s).dp
    val dpadSize = (124f * s).dp
    val faceBtnSize = (46f * s).dp
    val faceClusterSize = (138f * s).dp
    val stickSize = (102f * s).dp
    val l3r3Size = (34f * s).dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .alpha(config.opacity.coerceIn(0.2f, 1.0f))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // TOP-LEFT: L2 + L1
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Ds4PillButton(
                label = "L2",
                width = shoulderW,
                height = shoulderH,
                keycode = XKeycode.KEY_E,
                hapticsEnabled = config.hapticsEnabled,
                onKeyChange = ::dispatchKey
            )
            Ds4PillButton(
                label = "L1",
                width = shoulderW,
                height = shoulderH,
                keycode = XKeycode.KEY_Q,
                hapticsEnabled = config.hapticsEnabled,
                onKeyChange = ::dispatchKey
            )
        }

        // TOP-RIGHT: R2 + R1
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End
        ) {
            Ds4PillButton(
                label = "R2",
                width = shoulderW,
                height = shoulderH,
                keycode = XKeycode.KEY_O,
                hapticsEnabled = config.hapticsEnabled,
                onKeyChange = ::dispatchKey
            )
            Ds4PillButton(
                label = "R1",
                width = shoulderW,
                height = shoulderH,
                keycode = XKeycode.KEY_U,
                hapticsEnabled = config.hapticsEnabled,
                onKeyChange = ::dispatchKey
            )
        }

        // TOP-CENTER: SHARE | TOUCHPAD | OPTIONS
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Ds4PillButton(
                label = "SHARE",
                width = (56f * s).dp,
                height = (26f * s).dp,
                keycode = XKeycode.KEY_F12,
                fontSizeSp = 9.5f,
                hapticsEnabled = config.hapticsEnabled,
                onKeyChange = ::dispatchKey
            )
            Ds4PillButton(
                label = "TOUCHPAD",
                width = (108f * s).dp,
                height = (30f * s).dp,
                keycode = XKeycode.KEY_SPACE,
                fontSizeSp = 10f,
                hapticsEnabled = config.hapticsEnabled,
                onKeyChange = ::dispatchKey
            )
            Ds4PillButton(
                label = "OPTIONS",
                width = (62f * s).dp,
                height = (26f * s).dp,
                keycode = XKeycode.KEY_ENTER,
                fontSizeSp = 9.5f,
                hapticsEnabled = config.hapticsEnabled,
                onKeyChange = ::dispatchKey
            )
        }

        // BOTTOM-LEFT: D-PAD + LEFT ANALOG + L3
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = 6.dp, start = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy((12f * s).dp)
        ) {
            DualShockDPad(
                size = dpadSize,
                hapticsEnabled = config.hapticsEnabled,
                onKeyChange = ::dispatchKey
            )
            if (config.showAnalogSticks) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Ds4CircleButton(
                        label = "L3",
                        size = l3r3Size,
                        accentColor = Color(0xFFE6B87D),
                        fontSizeSp = 11f,
                        keycode = XKeycode.KEY_X,
                        hapticsEnabled = config.hapticsEnabled,
                        onKeyChange = ::dispatchKey
                    )
                    VirtualAnalogStick(
                        label = "L",
                        size = stickSize,
                        upKey = XKeycode.KEY_W,
                        downKey = XKeycode.KEY_S,
                        leftKey = XKeycode.KEY_A,
                        rightKey = XKeycode.KEY_D,
                        hapticsEnabled = config.hapticsEnabled,
                        onKeyChange = ::dispatchKey
                    )
                }
            }
        }

        // BOTTOM-RIGHT: RIGHT ANALOG + R3 + FACE BUTTONS
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy((12f * s).dp)
        ) {
            if (config.showAnalogSticks) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Ds4CircleButton(
                        label = "R3",
                        size = l3r3Size,
                        accentColor = Color(0xFFE6B87D),
                        fontSizeSp = 11f,
                        keycode = XKeycode.KEY_M,
                        hapticsEnabled = config.hapticsEnabled,
                        onKeyChange = ::dispatchKey
                    )
                    VirtualAnalogStick(
                        label = "R",
                        size = stickSize,
                        upKey = XKeycode.KEY_I,
                        downKey = XKeycode.KEY_K,
                        leftKey = XKeycode.KEY_J,
                        rightKey = XKeycode.KEY_L,
                        hapticsEnabled = config.hapticsEnabled,
                        onKeyChange = ::dispatchKey
                    )
                }
            }

            // PS4 Diamond Face Cluster
            Box(modifier = Modifier.size(faceClusterSize)) {
                Ds4CircleButton(
                    label = "△",
                    size = faceBtnSize,
                    accentColor = PsTriangleColor,
                    fontSizeSp = 19f,
                    keycode = XKeycode.KEY_C,
                    hapticsEnabled = config.hapticsEnabled,
                    onKeyChange = ::dispatchKey,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
                Ds4CircleButton(
                    label = "□",
                    size = faceBtnSize,
                    accentColor = PsSquareColor,
                    fontSizeSp = 18f,
                    keycode = XKeycode.KEY_V,
                    hapticsEnabled = config.hapticsEnabled,
                    onKeyChange = ::dispatchKey,
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                Ds4CircleButton(
                    label = "○",
                    size = faceBtnSize,
                    accentColor = PsCircleColor,
                    fontSizeSp = 19f,
                    keycode = XKeycode.KEY_B,
                    hapticsEnabled = config.hapticsEnabled,
                    onKeyChange = ::dispatchKey,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
                Ds4CircleButton(
                    label = "✕",
                    size = faceBtnSize,
                    accentColor = PsCrossColor,
                    fontSizeSp = 18f,
                    keycode = XKeycode.KEY_N,
                    hapticsEnabled = config.hapticsEnabled,
                    onKeyChange = ::dispatchKey,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

@Composable
private fun Ds4PillButton(
    label: String,
    width: Dp,
    height: Dp,
    keycode: XKeycode,
    hapticsEnabled: Boolean,
    onKeyChange: (XKeycode, Boolean) -> Unit,
    fontSizeSp: Float = 12f,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(10.dp))
            .background(if (pressed) PadPressed else PadSurface)
            .border(1.2.dp, if (pressed) Color.White else PadBorder, RoundedCornerShape(10.dp))
            .pointerInput(keycode, hapticsEnabled) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onKeyChange(keycode, true)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val stillDown = event.changes.any { it.id == down.id && it.pressed }
                            event.changes.filter { it.id == down.id }.forEach { it.consume() }
                            if (!stillDown) break
                        }
                    } finally {
                        pressed = false
                        onKeyChange(keycode, false)
                    }
                }
            }
    ) {
        Text(
            text = label,
            color = if (pressed) Color.White else PadText,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun Ds4CircleButton(
    label: String,
    size: Dp,
    accentColor: Color,
    fontSizeSp: Float,
    keycode: XKeycode,
    hapticsEnabled: Boolean,
    onKeyChange: (XKeycode, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (pressed) accentColor.copy(alpha = 0.88f) else PadSurface)
            .border(1.5.dp, if (pressed) Color.White else accentColor.copy(alpha = 0.85f), CircleShape)
            .pointerInput(keycode, hapticsEnabled) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onKeyChange(keycode, true)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val stillDown = event.changes.any { it.id == down.id && it.pressed }
                            event.changes.filter { it.id == down.id }.forEach { it.consume() }
                            if (!stillDown) break
                        }
                    } finally {
                        pressed = false
                        onKeyChange(keycode, false)
                    }
                }
            }
    ) {
        Text(
            text = label,
            color = if (pressed) Color.White else accentColor,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
private fun DualShockDPad(
    size: Dp,
    hapticsEnabled: Boolean,
    onKeyChange: (XKeycode, Boolean) -> Unit
) {
    var upPressed by remember { mutableStateOf(false) }
    var downPressed by remember { mutableStateOf(false) }
    var leftPressed by remember { mutableStateOf(false) }
    var rightPressed by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

    fun applyDirs(u: Boolean, d: Boolean, l: Boolean, r: Boolean) {
        if (u != upPressed) { upPressed = u; onKeyChange(XKeycode.KEY_UP, u) }
        if (d != downPressed) { downPressed = d; onKeyChange(XKeycode.KEY_DOWN, d) }
        if (l != leftPressed) { leftPressed = l; onKeyChange(XKeycode.KEY_LEFT, l) }
        if (r != rightPressed) { rightPressed = r; onKeyChange(XKeycode.KEY_RIGHT, r) }
    }

    val armThick = size * 0.34f
    val armLen = size * 0.36f

    Box(
        modifier = Modifier
            .size(size)
            .pointerInput(hapticsEnabled) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                    fun updateFromPos(pos: Offset) {
                        val cx = this@awaitEachGesture.size.width / 2f
                        val cy = this@awaitEachGesture.size.height / 2f
                        val dx = (pos.x - cx) / (cx.coerceAtLeast(1f))
                        val dy = (pos.y - cy) / (cy.coerceAtLeast(1f))
                        val dead = 0.22f
                        applyDirs(
                            u = dy < -dead,
                            d = dy > dead,
                            l = dx < -dead,
                            r = dx > dead
                        )
                    }

                    updateFromPos(down.position)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                change?.consume()
                                break
                            }
                            change.consume()
                            updateFromPos(change.position)
                        }
                    } finally {
                        applyDirs(false, false, false, false)
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(armThick)
                .background(PadSurface)
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(width = armThick, height = armLen)
                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                .background(if (upPressed) PadPressed else PadSurface)
                .border(1.2.dp, if (upPressed) Color.White else PadBorder, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
        ) { Text("▲", color = PadText, fontSize = 13.sp) }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .size(width = armThick, height = armLen)
                .clip(RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp))
                .background(if (downPressed) PadPressed else PadSurface)
                .border(1.2.dp, if (downPressed) Color.White else PadBorder, RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp))
        ) { Text("▼", color = PadText, fontSize = 13.sp) }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(width = armLen, height = armThick)
                .clip(RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp))
                .background(if (leftPressed) PadPressed else PadSurface)
                .border(1.2.dp, if (leftPressed) Color.White else PadBorder, RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp))
        ) { Text("◀", color = PadText, fontSize = 13.sp) }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(width = armLen, height = armThick)
                .clip(RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
                .background(if (rightPressed) PadPressed else PadSurface)
                .border(1.2.dp, if (rightPressed) Color.White else PadBorder, RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
        ) { Text("▶", color = PadText, fontSize = 13.sp) }
    }
}

@Composable
private fun VirtualAnalogStick(
    label: String,
    size: Dp,
    upKey: XKeycode,
    downKey: XKeycode,
    leftKey: XKeycode,
    rightKey: XKeycode,
    hapticsEnabled: Boolean,
    onKeyChange: (XKeycode, Boolean) -> Unit
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var isActive by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

    var uState by remember { mutableStateOf(false) }
    var dState by remember { mutableStateOf(false) }
    var lState by remember { mutableStateOf(false) }
    var rState by remember { mutableStateOf(false) }

    fun applyStick(u: Boolean, d: Boolean, l: Boolean, r: Boolean) {
        if (u != uState) { uState = u; onKeyChange(upKey, u) }
        if (d != dState) { dState = d; onKeyChange(downKey, d) }
        if (l != lState) { lState = l; onKeyChange(leftKey, l) }
        if (r != rState) { rState = r; onKeyChange(rightKey, r) }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .pointerInput(upKey, downKey, leftKey, rightKey, hapticsEnabled) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isActive = true
                    if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                    val cx = this@awaitEachGesture.size.width / 2f
                    val cy = this@awaitEachGesture.size.height / 2f
                    val maxRadius = (this@awaitEachGesture.size.width * 0.34f).coerceAtLeast(1f)

                    fun updateStick(pos: Offset) {
                        var dx = pos.x - cx
                        var dy = pos.y - cy
                        val dist = hypot(dx, dy)
                        if (dist > maxRadius) {
                            val scale = maxRadius / dist
                            dx *= scale
                            dy *= scale
                        }
                        knobOffset = Offset(dx, dy)
                        val nx = dx / maxRadius
                        val ny = dy / maxRadius
                        val dead = 0.28f
                        applyStick(
                            u = ny < -dead,
                            d = ny > dead,
                            l = nx < -dead,
                            r = nx > dead
                        )
                    }

                    updateStick(down.position)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                change?.consume()
                                break
                            }
                            change.consume()
                            updateStick(change.position)
                        }
                    } finally {
                        isActive = false
                        knobOffset = Offset.Zero
                        applyStick(false, false, false, false)
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val outerR = this.size.minDimension / 2f - 2f
            drawCircle(
                color = PadSurface,
                radius = outerR
            )
            drawCircle(
                color = if (isActive) Color.White else PadBorder,
                radius = outerR,
                style = Stroke(width = 2.5f)
            )
            val center = Offset(this.size.width / 2f, this.size.height / 2f) + knobOffset
            val knobR = outerR * 0.44f
            drawCircle(
                color = if (isActive) PadPressed else Color(0xD938181E),
                radius = knobR,
                center = center
            )
            drawCircle(
                color = if (isActive) Color.White else PadBorder,
                radius = knobR,
                center = center,
                style = Stroke(width = 2.5f)
            )
        }
        if (!isActive) {
            Text(label, color = PadText.copy(alpha = 0.7f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}
