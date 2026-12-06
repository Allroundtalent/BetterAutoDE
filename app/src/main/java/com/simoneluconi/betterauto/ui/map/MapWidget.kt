package com.simoneluconi.betterauto.ui.map

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simoneluconi.betterauto.R
import com.simoneluconi.betterauto.settings.LauncherSettings
import com.simoneluconi.betterauto.ui.carClickable
import com.simoneluconi.betterauto.ui.theme.LocalCarColors

@Composable
fun MapWidget(settings: LauncherSettings, modifier: Modifier = Modifier) {
    val colors = LocalCarColors.current
    val pkg = settings.preferredNavPackage.collectAsStateWithLifecycle().value?.trim()?.takeIf { it.isNotEmpty() }
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(32.dp)
    val app = remember(ctx, pkg) {
        pkg?.let { p ->
            runCatching {
                val pm = ctx.packageManager
                val ai = pm.getApplicationInfo(p, 0)
                pm.getApplicationLabel(ai).toString() to pm.getApplicationIcon(ai).toBitmap(128, 128).asImageBitmap()
            }.getOrNull()
        }
    }
    val title = app?.first ?: pkg ?: stringResource(R.string.widget_map)
    val sub = if (app != null) "Navi starten" else if (pkg != null) pkg else "Navi wählen"

    Box(
        modifier.clip(shape).background(colors.surface).carClickable(shape, title) {
            if (pkg != null) settings.launchPreferredNavOrFallback(ctx) { NavPickerOpen.show() } else NavPickerOpen.show()
        }.padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            app?.second?.let { Image(it, title, Modifier.size(64.dp).clip(RoundedCornerShape(16.dp))) }
            BasicText(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(colors.text, 22.sp, FontWeight.SemiBold))
            BasicText(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(colors.text2, 14.sp))
        }
    }
}
