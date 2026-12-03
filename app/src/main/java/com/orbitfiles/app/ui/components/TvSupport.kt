package com.orbitfiles.app.ui.components

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.orbitfiles.app.ui.theme.OrbitColors

fun Context.isAndroidTv(): Boolean {
    val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    val hasLeanback = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    return isTvMode || hasLeanback
}

@Composable
fun rememberIsTv(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        context.isAndroidTv()
    }
}

@Composable
fun rememberIsWideLayout(): Boolean {
    val isTv = rememberIsTv()
    val widthDp = LocalConfiguration.current.screenWidthDp
    return isTv || widthDp >= 600
}

/**
 * Adds a high-contrast TV D-pad focus border and smooth scale animation without adding
 * an extra `.focusable()` node (preserving single-stop D-pad navigation on clickable/button items).
 */
fun Modifier.tvFocusHighlight(
    shape: Shape = RoundedCornerShape(14.dp),
    enableScale: Boolean = true
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val isTv = rememberIsTv()
    val targetScale = if (isFocused && enableScale) {
        if (isTv) 1.04f else 1.015f
    } else {
        1f
    }
    val scale by animateFloatAsState(targetValue = targetScale, label = "tvFocusScale")
    val borderColor = OrbitColors.Primary
    this
        .onFocusChanged { isFocused = it.hasFocus }
        .then(
            if (enableScale) Modifier.scale(scale) else Modifier
        )
        .then(
            if (isFocused) {
                Modifier.border(if (isTv) 3.dp else 2.5.dp, borderColor, shape)
            } else {
                Modifier
            }
        )
}
