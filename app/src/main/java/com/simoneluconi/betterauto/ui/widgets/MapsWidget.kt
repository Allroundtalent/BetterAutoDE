package com.simoneluconi.betterauto.ui.widgets

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simoneluconi.betterauto.R
import com.simoneluconi.betterauto.settings.LauncherSettings
import com.simoneluconi.betterauto.settings.Section
import com.simoneluconi.betterauto.ui.CarLabel
import com.simoneluconi.betterauto.ui.apps.PictureListener
import com.simoneluconi.betterauto.ui.apps.forwardTouch
import com.simoneluconi.betterauto.ui.carClickable
import com.simoneluconi.betterauto.ui.map.NavPickerOpen
import com.simoneluconi.betterauto.ui.map.resolveNavTargetPackage
import com.simoneluconi.betterauto.ui.theme.LocalCarColors
import com.simoneluconi.betterauto.projection.PhoneAppDisplay

@SuppressLint("ClickableViewAccessibility")
@Composable
fun MapsWidget(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = remember(context) { LauncherSettings.get(context) }
    val preferredPkg by settings.preferredNavPackage.collectAsStateWithLifecycle()
    val size by settings.phoneAppSize.collectAsStateWithLifecycle()
    val section by settings.section.collectAsStateWithLifecycle()
    val targetPkg = remember(context, preferredPkg) {
        resolveNavTargetPackage(context, preferredPkg)
    }
    val colors = LocalCarColors.current
    val launcherDensity = LocalDensity.current.density
    val scale = size.scale.toFloat()
    val pictureListener = remember { PictureListener(context, launcherDensity, scale) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    var startingStream by remember(targetPkg) { mutableStateOf(targetPkg != null) }
    LaunchedEffect(section, targetPkg) {
        if (section == Section.PHONE_APP) { pictureListener.pause() }
        else {
            pictureListener.resume()
            val pkg = targetPkg
            if (pkg != null && PhoneAppDisplay.open.value != pkg) {
                startingStream = true; delay(600L)
                if (section != Section.PHONE_APP && PhoneAppDisplay.open.value != pkg) runCatching { PhoneAppDisplay.open(pkg) }
            }
            startingStream = false
        }
    }
    LaunchedEffect(scale, launcherDensity) {
        pictureListener.rescale(scale, launcherDensity)
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> pictureListener.resume()
                Lifecycle.Event.ON_STOP -> pictureListener.pause()
                else -> Unit
            }
        }
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || section == Section.PHONE_APP) pictureListener.pause() else pictureListener.resume()
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val shape = RoundedCornerShape(32.dp)
    val pillShape = RoundedCornerShape(50)

    Box(
        modifier
            .clip(shape)
            .background(colors.appBackdrop),
    ) {
        val navLabel = remember(context, targetPkg) {
            targetPkg?.let { pkg ->
                runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
            }
        }
        if (navLabel != null) {
            CarLabel(
                if (startingStream) "$navLabel wird geladen..." else navLabel,
                18.sp,
                colors.text.copy(alpha = 0.65f),
                weight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (targetPkg != null) {
            AndroidView(
                factory = { viewContext ->
                    TextureView(viewContext).apply {
                        isOpaque = true
                        surfaceTextureListener = pictureListener
                        setOnTouchListener { view, event ->
                            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                                view.parent?.requestDisallowInterceptTouchEvent(true)
                            }
                            if (event.actionMasked == MotionEvent.ACTION_DOWN ||
                                event.actionMasked == MotionEvent.ACTION_MOVE ||
                                event.actionMasked == MotionEvent.ACTION_UP ||
                                event.actionMasked == MotionEvent.ACTION_POINTER_DOWN ||
                                event.actionMasked == MotionEvent.ACTION_POINTER_UP ||
                                event.actionMasked == MotionEvent.ACTION_CANCEL
                            ) {
                                forwardTouch(event)
                            }
                            true
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(14.dp)
                .clip(pillShape)
                .background(colors.surface.copy(alpha = 0.85f))
                .carClickable(pillShape, stringResource(R.string.home_edit_change)) { NavPickerOpen.show() }
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            CarLabel(stringResource(R.string.home_edit_change), 15.sp, colors.text, weight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}
