package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.LocalAppStrings
import com.example.core.UiState
import com.example.core.spoken
import com.example.data.Ambulance
import com.example.data.DemoAmbulanceItem
import com.example.data.DemoSimulatedDispatch
import com.example.ui.components.Call102Card
import com.example.ui.components.CallButton
import com.example.ui.components.EmptyState
import com.example.ui.components.IconAction
import com.example.ui.components.LanguageButton
import com.example.ui.components.ListenButton
import com.example.ui.components.NearestHospitals
import com.example.ui.components.Notice
import com.example.ui.components.Paper
import com.example.ui.components.ParchaField
import com.example.ui.components.ParchaPage
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SectionTitle
import com.example.ui.components.StatusTag
import com.example.ui.components.TornSlipShape
import com.example.ui.components.pageWidth
import com.example.ui.components.stateItems
import com.example.ui.theme.DataType
import com.example.ui.theme.LocalParchaColors
import com.example.ui.theme.Tone
import com.example.viewmodel.PracticeViewModel
import kotlinx.coroutines.delay

private const val STALE_AFTER_MILLIS = 5 * 60_000L

/** @param ambulances null before sign-in, when the list cannot be read. */
@Composable
fun EmergencyScreen(
    ambulances: UiState<List<Ambulance>>?,
    practice: PracticeViewModel,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onToggleLanguage: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val dispatch by practice.dispatch.collectAsStateWithLifecycle()
    var note by rememberSaveable { mutableStateOf("") }
    // Ages on screen keep counting, and a position that goes stale drops off the list.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            now = System.currentTimeMillis()
        }
    }
    BackHandler(onBack = onBack)

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            InkTopBar(
                strings.ambulanceTitle,
                navigationIcon = {
                    IconAction(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        strings.back,
                        onBack,
                        Modifier.testTag("emergency_back_button"),
                    )
                },
            ) { LanguageButton(onToggleLanguage) }
        },
    ) { padding ->
        ParchaPage(Modifier.padding(padding).consumeWindowInsets(padding)) {
            item { Call102Card(Modifier.pageWidth().padding(top = 16.dp)) }
            item { NearestHospitals(Modifier.pageWidth()) }

            item { SectionTitle(strings.verifiedAmbulances, Modifier.pageWidth(), strings.askDriverEta) }
            if (ambulances == null) {
                item { EmptyState(strings.ambulancesNeedSignIn, Modifier.pageWidth()) }
            } else {
                stateItems(
                    state = if (ambulances is UiState.Success) {
                        UiState.Success(ambulances.data.filter { it.isFreshForRealEmergency(now) })
                    } else {
                        ambulances
                    },
                    key = { it.id },
                    failedTitle = { it.ambulancesFailed },
                    onRetry = onRetry,
                    empty = { EmptyState(strings.noVerifiedAmbulances) },
                ) { AmbulanceRow(it, now) }
            }

            item { SectionTitle(strings.practiceTitle, Modifier.pageWidth()) }
            item { Notice(strings.practiceNotice, LocalParchaColors.current.marigold, Modifier.pageWidth()) }
            item {
                ParchaField(note, { note = it }, strings.practiceNote, Modifier.pageWidth(), maxLength = 200)
            }
            items(practice.ambulances, key = { it.id }) { unit ->
                Column(Modifier.pageWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PracticeUnit(
                        unit = unit,
                        now = now,
                        canRequest = dispatch?.status !in listOf("REQUESTED", "ACCEPTED"),
                        onRequest = { practice.request(unit, note) },
                    )
                    // The answer appears right under the unit that was asked, and scrolls itself into view.
                    dispatch?.takeIf { it.ambulance.id == unit.id }?.let { current ->
                        val intoView = remember { BringIntoViewRequester() }
                        LaunchedEffect(current.status) { intoView.bringIntoView() }
                        PracticeStatus(
                            current, now, practice::setDispatchStatus, practice::clearDispatch,
                            Modifier.bringIntoViewRequester(intoView),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AmbulanceRow(ambulance: Ambulance, now: Long) {
    val strings = LocalAppStrings.current
    val about = listOf(strings.signUp.ambulanceTypeName(ambulance.ambulanceType), ambulance.driverName)
        .filter(String::isNotBlank).joinToString(", ")
    val updated = strings.updatedAt(strings.timeAgo(ambulance.lastReport()?.toDate()?.time, now))
    Paper {
        UnitHeading(
            ambulance.vehicleReg, DataType.title, strings.statusVerified, LocalParchaColors.current.success, spoken(about, updated),
        )
        Text(about, style = MaterialTheme.typography.bodyLarge)
        Text(
            updated,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        CallButton(ambulance.driverPhone)
    }
}

/** The name of an ambulance with its tag and its listen button. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnitHeading(name: String, style: TextStyle, tag: String, tone: Tone, details: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, style = style)
            StatusTag(tag, tone)
        }
        ListenButton(spoken(name, tag, details), name)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PracticeStatus(
    dispatch: DemoSimulatedDispatch,
    now: Long,
    onStatus: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val strings = LocalAppStrings.current
    val title = when (dispatch.status) {
        "REQUESTED" -> strings.practiceRequested
        "ACCEPTED" -> strings.practiceAccepted
        "REJECTED" -> strings.practiceRejected
        else -> strings.practiceCancelled
    }
    Paper(modifier, shape = TornSlipShape) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            ListenButton(spoken(title, dispatch.ambulance.serviceName, dispatch.note), title)
            IconAction(Icons.Rounded.Close, strings.close, onClose)
        }
        Text(dispatch.ambulance.serviceName, style = MaterialTheme.typography.bodyLarge)
        if (dispatch.note.isNotBlank()) Text(dispatch.note, style = MaterialTheme.typography.bodyMedium)
        Text(
            strings.updatedAt(strings.timeAgo(dispatch.updatedMillis, now)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (dispatch.status == "REQUESTED") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(strings.practiceAccept, { onStatus("ACCEPTED") }, Modifier.testTag("accept_sim_button"))
                SecondaryButton(strings.practiceDecline, { onStatus("REJECTED") })
                SecondaryButton(strings.practiceCancel, { onStatus("CANCELLED") })
            }
        } else {
            CallButton("102", label = strings.call102)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PracticeUnit(
    unit: DemoAmbulanceItem,
    now: Long,
    canRequest: Boolean,
    onRequest: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val stale = now - unit.lastUpdatedMillis > STALE_AFTER_MILLIS
    val vehicle = "${unit.vehicleReg}, ${strings.signUp.ambulanceTypeName(unit.ambulanceType)}"
    val driver = "${unit.driverName}, ${unit.serviceArea}"
    val updated = strings.updatedAt(strings.timeAgo(unit.lastUpdatedMillis, now))
    Paper {
        UnitHeading(
            unit.serviceName,
            MaterialTheme.typography.titleMedium,
            strings.demo,
            LocalParchaColors.current.marigold,
            spoken(vehicle, driver, updated, strings.practiceTooOld.takeIf { stale }),
        )
        Text(vehicle, style = MaterialTheme.typography.bodyMedium)
        Text(driver, style = MaterialTheme.typography.bodyMedium)
        Text(
            updated,
            style = MaterialTheme.typography.bodySmall,
            color = muted,
        )
        if (stale) Text(strings.practiceTooOld, style = MaterialTheme.typography.bodyMedium, color = muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(
                strings.practiceSend,
                onRequest,
                Modifier.testTag("request_sim_${unit.id}"),
                enabled = !stale && canRequest,
            )
            CallButton(unit.demoPhone, label = strings.call102)
        }
    }
}
