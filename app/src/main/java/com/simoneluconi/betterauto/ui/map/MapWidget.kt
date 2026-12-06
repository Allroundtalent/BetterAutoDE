package com.simoneluconi.betterauto.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simoneluconi.betterauto.R
import com.simoneluconi.betterauto.map.nav.Navigation
import com.simoneluconi.betterauto.map.roads.RoadInfo
import com.simoneluconi.betterauto.settings.*
import com.simoneluconi.betterauto.ui.carClickable
import com.simoneluconi.betterauto.ui.theme.LocalCarColors

private const val WIDGET_TILT = 30.0
private val CARD_MIN_W = 280.dp
private val CARD_MIN_H = 220.dp

@Composable
fun MapWidget(settings: LauncherSettings, modifier: Modifier = Modifier) {
    val colors = LocalCarColors.current
    val orientation by settings.mapOrientation.collectAsStateWithLifecycle()
    val zoom by settings.mapZoom.collectAsStateWithLifecycle()
    val autoZoom by settings.mapAutoZoom.collectAsStateWithLifecycle()
    val showLimit by settings.showSpeedLimit.collectAsStateWithLifecycle()
    val limit = RoadInfo.state.collectAsStateWithLifecycle().value?.limit
    val nav by Navigation.state.collectAsStateWithLifecycle()
    val pkg = settings.preferredNavPackage.collectAsStateWithLifecycle().value?.trim()?.takeIf { it.isNotEmpty() }
    val state = remember { CarMapState(zoom.level - 1, tilt = WIDGET_TILT) }
    LaunchedEffect(zoom) { state.setDefaultZoom(zoom.level - 1) }
    val context = LocalContext.current
    val shape = RoundedCornerShape(32.dp)
    val label = pkg?.let { pName ->
        remember(pName) {
            runCatching<String> {
                context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pName, 0)).toString()
            }.getOrDefault(pName)
        }
    }
    BoxWithConstraints(
        modifier.clip(shape).background(colors.map.land).carClickable(shape, stringResource(R.string.widget_map)) {
            settings.launchPreferredNavOrFallback(context) { settings.setSection(Section.MAP) }
        },
    ) {
        CarMap(state, orientation, interactive = false, Modifier.fillMaxSize(), arrow = 50.dp, autoZoom = autoZoom)
        Box(Modifier.matchParentSize().pointerInput(Unit) {})
        val roomForCard = maxWidth >= CARD_MIN_W && maxHeight >= CARD_MIN_H
        Column(Modifier.align(Alignment.TopStart).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            nav?.takeIf { roomForCard }?.let { ManeuverCard(it, compact = true) }
            MapStatus(compact = true)
        }
        if (label != null) {
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp)
                    .clip(RoundedCornerShape(16.dp)).background(Color(0xCC121212))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                BasicText(label, style = TextStyle(color = Color.White, fontSize = TextUnit(18f, TextUnitType.Sp)))
            }
        }
        MapAttribution(Modifier.align(Alignment.BottomStart).padding(10.dp))
        if (showLimit && limit != null) SpeedLimitSign(limit, 60.dp, Modifier.align(Alignment.BottomEnd).padding(14.dp))
    }
}
