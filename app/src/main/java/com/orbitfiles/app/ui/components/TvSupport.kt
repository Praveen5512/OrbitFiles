package com.orbitfiles.app.ui.components

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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

@Composable
fun rememberIsTv(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }
}

@Composable
fun rememberIsWideLayout(): Boolean {
    val isTv = rememberIsTv()
    val widthDp = LocalConfiguration.current.screenWidthDp
    return isTv || widthDp >= 600
}

fun Modifier.tvFocusHighlight(
    shape: Shape = RoundedCornerShape(14.dp),
    enableScale: Boolean = true
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val borderColor = OrbitColors.Primary
    this
        .onFocusChanged { isFocused = it.isFocused }
        .focusable()
        .then(
            if (isFocused) {
                Modifier
                    .then(if (enableScale) Modifier.scale(1.015f) else Modifier)
                    .border(2.5.dp, borderColor, shape)
            } else {
                Modifier
            }
        )
}
