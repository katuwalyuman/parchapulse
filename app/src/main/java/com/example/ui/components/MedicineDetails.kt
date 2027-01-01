package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MedicalInformation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.core.LocalAppLanguage
import com.example.core.LocalAppStrings
import com.example.core.packLines
import com.example.core.useLines
import com.example.core.usesSpeech
import com.example.data.PrescriptionMedicine

/** What the medicine is mainly used for, one line for each ingredient. Large, because it is what people look for. */
@Composable
fun MedicineUses(medicine: PrescriptionMedicine, modifier: Modifier = Modifier) {
    val strings = LocalAppStrings.current
    val language = LocalAppLanguage.current
    val lines = remember(medicine, language) { useLines(medicine, strings, language) }
    val speech = remember(medicine, language) { usesSpeech(medicine, strings, language) }
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.MedicalInformation, contentDescription = null, Modifier.size(44.dp))
                Text(strings.pack.usedFor, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                ListenButton(speech, strings.pack.usedFor, large = true)
            }
            lines.forEach { (ingredient, use) ->
                Text(
                    buildAnnotatedString {
                        if (ingredient.isNotEmpty()) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("$ingredient: ") }
                        append(use)
                    },
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
        }
    }
}

/** What is printed on the pack. Lines that could not be read are left out. */
@Composable
fun PackDetails(medicine: PrescriptionMedicine, modifier: Modifier = Modifier) {
    val lines = packLines(medicine, LocalAppStrings.current)
    if (lines.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach { (label, value) ->
            Text(
                buildAnnotatedString {
                    append("$label: ")
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(value) }
                },
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}
