package dev.remotepi

import android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

private val LocalDimmedDialogCount = staticCompositionLocalOf<MutableIntState?> { null }

@Composable
internal fun RemoteDialogHost(modifier: Modifier, content: @Composable () -> Unit) {
    val dimmedDialogs = remember { mutableIntStateOf(0) }
    CompositionLocalProvider(LocalDimmedDialogCount provides dimmedDialogs) {
        Box(modifier) {
            content()
            if (dimmedDialogs.intValue > 0) {
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .6f)))
            }
        }
    }
}

@Composable
internal fun RemoteAlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    containerColor: Color = AlertDialogDefaults.containerColor,
) {
    val dimmedDialogs = LocalDimmedDialogCount.current
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            if (dimmedDialogs != null && window != null) DisposableEffect(window, dimmedDialogs) {
                // Dim the inset-safe content instead of the system bars when a host can draw the scrim.
                window.clearFlags(FLAG_DIM_BEHIND)
                dimmedDialogs.intValue++
                onDispose { dimmedDialogs.intValue-- }
            }
            title()
        },
        text = text,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        containerColor = containerColor,
    )
}
