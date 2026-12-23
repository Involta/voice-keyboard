package com.involta.voice.dictation

import com.involta.voice.R
import androidx.compose.ui.res.stringResource
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Диалог по центру экрана, когда
 * доступа к микрофону нет и система больше не спрашивает (или только что нажали «Запретить»).
 * Затемнение даёт само окно; тап мимо карточки закрывает диалог.
 */
@Composable
fun RuMicDeniedDialogContent(
    context: Context,
    dismiss: () -> Unit,
    openSettings: () -> Unit = { dismiss(); RuMicPermission.openSettings(context) },
) {
    val font = com.involta.voice.Volki.family(context)
    Box(
        Modifier.fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, indication = null) { dismiss() }
    ) {
        Column(
            Modifier.align(Alignment.Center)
                .padding(horizontal = 8.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(RuColors.Background)
                // Тап по самому диалогу не закрывает его.
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
                .padding(start = 24.dp, end = 16.dp, top = 22.dp, bottom = 12.dp)
        ) {
            Text(
                stringResource(R.string.mic_denied),
                style = TextStyle(fontFamily = font, fontSize = 17.sp, lineHeight = 23.sp, color = RuColors.Text)
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                DialogButton(stringResource(R.string.cancel), font, RuColors.Text.copy(alpha = 0.7f)) { dismiss() }
                Spacer(Modifier.width(4.dp))
                DialogButton(stringResource(R.string.mic_open_settings), font, RuColors.Blue) { openSettings() }
            }
        }
    }
}

@Composable
private fun DialogButton(text: String, font: androidx.compose.ui.text.font.FontFamily, color: Color, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(text, style = TextStyle(fontFamily = font, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = color))
    }
}
