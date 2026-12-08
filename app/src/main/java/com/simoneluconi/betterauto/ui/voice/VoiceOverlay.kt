package com.simoneluconi.betterauto.ui.voice

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simoneluconi.betterauto.ui.CarIcon
import com.simoneluconi.betterauto.ui.CarIcons
import com.simoneluconi.betterauto.ui.CarLabel
import com.simoneluconi.betterauto.ui.theme.LocalCarColors
import com.simoneluconi.betterauto.voice.GeminiVoice
import com.simoneluconi.betterauto.voice.Speech

@Composable
fun VoiceOverlay(modifier: Modifier = Modifier) {
    val isListening by GeminiVoice.isListening.collectAsStateWithLifecycle()
    val statusText by GeminiVoice.statusText.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var wakeOn by remember { mutableStateOf(GeminiVoice.wakeWordEnabled) }
    androidx.compose.runtime.LaunchedEffect(isListening, statusText) {
        wakeOn = GeminiVoice.wakeWordEnabled
    }
    val visible = isListening || statusText.isNotBlank()
    val colors = LocalCarColors.current
    val shape = RoundedCornerShape(24.dp)

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Row(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 760.dp)
                .shadow(16.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(if (wakeOn) colors.album else colors.surface2)
                    .clickable { wakeOn = !wakeOn; GeminiVoice.setWakeWordEnabled(context, wakeOn) },
                contentAlignment = Alignment.Center,
            ) {
                CarIcon(CarIcons.Mic, if (wakeOn) colors.onAlbum else colors.text, Modifier.size(20.dp))
            }
            CarLabel(
                text = if (isListening && statusText.isBlank()) "Höre zu..." else statusText,
                size = 18.sp,
                color = colors.text,
                modifier = Modifier.weight(1f, fill = false),
                weight = FontWeight.Medium,
                maxLines = 4,
            )
            if (statusText.contains("Senden oder abbrechen?", ignoreCase = true)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.album)
                        .clickable { GeminiVoice.confirmSend(context) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CarLabel("Senden", 16.sp, colors.onAlbum, weight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface2)
                        .clickable { GeminiVoice.cancelSend(context) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CarLabel("Abbrechen", 16.sp, colors.text, weight = FontWeight.Bold)
                }
            }
        }
    }
}
