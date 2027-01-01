package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.core.AppStrings
import com.example.core.LocalAppStrings
import com.example.core.UiState
import com.example.core.dialPhoneNumber
import com.example.core.openNearestHospitals
import com.example.core.spoken
import com.example.ui.theme.DataType
import com.example.ui.theme.LocalParchaColors
import com.example.ui.theme.Tone

/** Keeps text to a readable width on tablets and desktops. */
fun Modifier.pageWidth(): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp)

@Composable
fun ParchaPage(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding(),
        state = state,
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** The ink field at the top of a screen. It runs on from the app bar. */
@Composable
fun Masthead(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = LocalParchaColors.current
    Surface(color = colors.inkField, contentColor = colors.onInkField, modifier = modifier.fillMaxWidth()) {
        Column(
            Modifier.pageWidth().padding(top = 12.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineLarge,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                ListenButton(spoken(title, body), title)
            }
            if (body != null) Text(body, style = MaterialTheme.typography.bodyLarge, color = colors.onInkFieldMuted)
            content?.invoke(this)
        }
    }
}

@Composable
fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    Column(modifier.fillMaxWidth().padding(top = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).semantics { heading() })
            ListenButton(spoken(title, note), title)
            if (actionLabel != null) TextButton(onClick = onAction) { Text(actionLabel) }
        }
        if (note != null) {
            Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One sheet of paper on the counter. Pass [TornSlipShape] for something torn off a pad. */
@Composable
fun Paper(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheet = @Composable {
        Column(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = if (shape === TornSlipShape) 28.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
    if (onClick == null) {
        Surface(modifier.fillMaxWidth(), shape = shape, content = sheet)
    } else {
        val source = remember { MutableInteractionSource() }
        Surface(onClick, modifier.fillMaxWidth().tactile(source), shape = shape, interactionSource = source, content = sheet)
    }
}

@Composable
fun StatusTag(text: String, tone: Tone, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = tone.onWash,
        modifier = modifier.background(tone.wash, MaterialTheme.shapes.extraSmall).padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** The tag for a stored review status. */
@Composable
fun ReviewStatusTag(status: String, modifier: Modifier = Modifier) {
    val colors = LocalParchaColors.current
    val tone = when (status) {
        "VERIFIED" -> colors.success
        "REJECTED", "SUSPENDED" -> colors.danger
        else -> colors.marigold
    }
    StatusTag(LocalAppStrings.current.statusName(status), tone, modifier)
}

@Composable
fun Notice(
    body: String,
    tone: Tone,
    modifier: Modifier = Modifier,
    title: String? = null,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = tone.wash, contentColor = tone.onWash) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (title != null) Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(body, style = MaterialTheme.typography.bodyMedium)
                }
                ListenButton(spoken(title, body), title ?: body)
            }
            if (actionLabel != null) {
                TextButton(
                    onClick = onAction,
                    colors = ButtonDefaults.textButtonColors(contentColor = tone.onWash),
                    contentPadding = PaddingValues(0.dp),
                ) { Text(actionLabel) }
            }
        }
    }
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FoldLine()
        ReadableText(text)
        if (actionLabel != null) SecondaryButton(actionLabel, onAction)
        FoldLine()
    }
}

/** A sentence or two with its own listen button. */
@Composable
fun ReadableText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = style, color = color)
        ListenButton(text, text)
    }
}

/** Shows a loading, failed, empty or filled list the same way on every screen. */
fun <T> LazyListScope.stateItems(
    state: UiState<List<T>>,
    key: (T) -> Any,
    failedTitle: (AppStrings) -> String,
    onRetry: () -> Unit,
    empty: @Composable () -> Unit,
    row: @Composable (T) -> Unit,
) {
    when (state) {
        UiState.Idle, UiState.Loading -> item { LoadingLines(Modifier.pageWidth()) }
        is UiState.Error -> item {
            val strings = LocalAppStrings.current
            Notice(
                title = failedTitle(strings),
                body = state.message(strings),
                tone = LocalParchaColors.current.danger,
                actionLabel = strings.tryAgain,
                onAction = onRetry,
                modifier = Modifier.pageWidth(),
            )
        }
        is UiState.Success ->
            if (state.data.isEmpty()) {
                item { Box(Modifier.pageWidth()) { empty() } }
            } else {
                items(state.data, key = key) { Box(Modifier.animateItem().pageWidth()) { row(it) } }
            }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        shape = MaterialTheme.shapes.small,
        colors = colors,
        interactionSource = source,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = 52.dp).tactile(source),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), color = LocalContentColor.current, strokeWidth = 2.5.dp)
            Spacer(Modifier.width(10.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text)
    }
}

@Composable
fun marigoldButtonColors(): ButtonColors = LocalParchaColors.current.marigold.let {
    ButtonDefaults.buttonColors(containerColor = it.solid, contentColor = it.onSolid)
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val source = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        interactionSource = source,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = 48.dp).tactile(source),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text)
    }
}

/** For text in a fixed space, such as tab labels and badges: it stops growing before it would be cut off. */
@Composable
fun SmallPrint(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.15f)), content)
}

@Composable
fun IconAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    count: String? = null,
) {
    val source = remember { MutableInteractionSource() }
    IconButton(onClick, modifier.size(48.dp).tactile(source), enabled = enabled, interactionSource = source) {
        BadgedBox(badge = { if (count != null) Badge { SmallPrint { Text(count) } } }) { Icon(icon, contentDescription = label) }
    }
}

@Composable
fun LanguageButton(onToggle: () -> Unit, modifier: Modifier = Modifier) {
    IconAction(
        Icons.Rounded.Translate,
        LocalAppStrings.current.switchLanguage,
        onToggle,
        modifier.testTag("language_toggle_button"),
    )
}

@Composable
fun CallButton(phone: String, modifier: Modifier = Modifier, label: String = LocalAppStrings.current.call) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    SecondaryButton(label, { dialPhoneNumber(context, phone, strings) }, modifier, Icons.Rounded.Call)
}

/** The number people need fastest, readable from across a room. */
@Composable
fun Call102Card(modifier: Modifier = Modifier, onSeeAmbulances: (() -> Unit)? = null) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val danger = LocalParchaColors.current.danger
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = danger.solid, contentColor = danger.onSolid) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("102", style = DataType.hotline)
                Column(Modifier.weight(1f)) {
                    Text(strings.call102Hint, style = MaterialTheme.typography.titleSmall)
                    Text(strings.call102NoLogin, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    text = strings.call102,
                    onClick = { dialPhoneNumber(context, "102", strings) },
                    icon = Icons.Rounded.Call,
                    colors = ButtonDefaults.buttonColors(containerColor = danger.onSolid, contentColor = danger.solid),
                    modifier = Modifier.weight(1f).testTag("call_102_button"),
                )
                ListenButton(spoken("102", strings.call102Hint, strings.call102NoLogin), strings.call102)
            }
            if (onSeeAmbulances != null) {
                TextButton(
                    onClick = onSeeAmbulances,
                    colors = ButtonDefaults.textButtonColors(contentColor = danger.onSolid),
                    modifier = Modifier.fillMaxWidth().testTag("open_emergency_button"),
                ) { Text(strings.findAmbulance) }
            }
        }
    }
}

/** Opens Google Maps with the hospitals around the user. */
@Composable
fun NearestHospitals(modifier: Modifier = Modifier) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    Paper(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.LocationOn, contentDescription = null, Modifier.size(40.dp), tint = LocalParchaColors.current.danger.solid)
            Text(strings.pack.nearestTitle, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            ListenButton(spoken(strings.pack.nearestTitle, strings.pack.nearestBody), strings.pack.nearestTitle)
        }
        Text(strings.pack.nearestBody, style = MaterialTheme.typography.bodyLarge)
        PrimaryButton(
            strings.pack.nearestButton,
            { openNearestHospitals(context, strings) },
            Modifier.fillMaxWidth().testTag("nearest_hospitals_button"),
            Icons.Rounded.LocationOn,
        )
    }
}

/** A field whose label and text can be heard. Use [large] for the one that matters most. */
@Composable
fun ParchaField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    error: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    minLines: Int = 1,
    maxLength: Int = 400,
    large: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(maxLength)) },
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        trailingIcon = { ListenButton(spoken(label, value.ifBlank { placeholder }, error), label) },
        textStyle = if (large) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
        singleLine = minLines == 1,
        minLines = minLines,
        maxLines = if (minLines == 1) 1 else 6,
        shape = MaterialTheme.shapes.small,
        keyboardOptions = KeyboardOptions(capitalization = capitalization, keyboardType = keyboardType),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun ConfirmRemoval(title: String, body: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val strings = LocalAppStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 4, overflow = TextOverflow.Ellipsis) },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(body, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                ListenButton(spoken(title, body), title)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(); onDismiss() },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("confirm_removal_button"),
            ) { Text(strings.remove) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } },
    )
}
