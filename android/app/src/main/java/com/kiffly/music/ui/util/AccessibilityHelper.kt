package com.kiffly.music.ui.util

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * Menunjukkan apakah pembaca layar (TalkBack / layanan FEEDBACK_SPOKEN atau Touch Exploration)
 * sedang aktif di perangkat saat ini.
 * Jika bernilai false, fitur dan pohon semantik khusus TalkBack dimatikan agar UI tetap cepat dan responsif.
 */
val LocalScreenReaderEnabled = compositionLocalOf { false }

fun isScreenReaderActive(context: Context): Boolean {
    val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        ?: return false
    if (!am.isEnabled) return false
    if (am.isTouchExplorationEnabled) return true
    return try {
        am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isNotEmpty()
    } catch (_: Exception) {
        false
    }
}

@Composable
fun rememberScreenReaderEnabled(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var enabled by remember(context) { mutableStateOf(isScreenReaderActive(context)) }

    DisposableEffect(context, lifecycleOwner) {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val refresh: () -> Unit = {
            enabled = isScreenReaderActive(context)
        }
        val a11yListener = AccessibilityManager.AccessibilityStateChangeListener { refresh() }
        val touchListener = AccessibilityManager.TouchExplorationStateChangeListener { refresh() }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refresh()
            }
        }

        am?.addAccessibilityStateChangeListener(a11yListener)
        am?.addTouchExplorationStateChangeListener(touchListener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        refresh()

        onDispose {
            am?.removeAccessibilityStateChangeListener(a11yListener)
            am?.removeTouchExplorationStateChangeListener(touchListener)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }

    return enabled
}

inline fun Modifier.talkBackSemantics(
    enabled: Boolean,
    mergeDescendants: Boolean = false,
    noinline properties: SemanticsPropertyReceiver.() -> Unit
): Modifier = if (enabled) this.semantics(mergeDescendants = mergeDescendants, properties = properties) else this

fun Modifier.talkBackClearSemantics(enabled: Boolean): Modifier =
    if (enabled) this.clearAndSetSemantics {} else this

fun Modifier.talkBackClearAndSetSemantics(
    enabled: Boolean,
    properties: SemanticsPropertyReceiver.() -> Unit
): Modifier = if (enabled) this.clearAndSetSemantics(properties) else this

fun Modifier.talkBackHeading(enabled: Boolean): Modifier =
    if (enabled) this.semantics { heading() } else this

fun talkBackDescription(enabled: Boolean, value: String?): String? =
    if (enabled) value else null

fun talkBackRole(enabled: Boolean, role: Role = Role.Button): Role? =
    if (enabled) role else null
