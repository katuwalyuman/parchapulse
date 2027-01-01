package com.example.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.core.LocalAppStrings
import com.example.core.LocalVoice

/**
 * Reads [text] aloud in the app's language. While it is being read, the same button stops it.
 * [name] tells screen readers what will be read. Use [large] for what matters most on a screen.
 */
@Composable
fun ListenButton(text: String, name: String, modifier: Modifier = Modifier, large: Boolean = false) {
    val voice = LocalVoice.current
    val strings = LocalAppStrings.current
    val source = remember { MutableInteractionSource() }
    val reading = voice.reading == text
    val onClick = { voice.toggle(text) }
    val icon = @Composable {
        Icon(
            if (reading) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = if (reading) strings.pack.stopVoice else strings.listenTo(name),
            modifier = Modifier.size(if (large) 34.dp else 28.dp),
        )
    }
    if (large) {
        FilledIconButton(onClick, modifier.size(60.dp).tactile(source), interactionSource = source, content = icon)
    } else {
        IconButton(onClick, modifier.size(48.dp).tactile(source), interactionSource = source, content = icon)
    }
}
