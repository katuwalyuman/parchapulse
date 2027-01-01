package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AppRegistration
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.LocalAppStrings
import com.example.core.UiState
import com.example.core.items
import com.example.core.spoken
import com.example.data.DuplicateIngredientWarning
import com.example.data.MedicationSchedule
import com.example.data.Prescription
import com.example.data.UserProfile
import com.example.ui.components.Call102Card
import com.example.ui.components.EmptyState
import com.example.ui.components.Entrance
import com.example.ui.components.FoldLine
import com.example.ui.components.ListenButton
import com.example.ui.components.Notice
import com.example.ui.components.ParchaPage
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SectionTitle
import com.example.ui.components.SlipIllustration
import com.example.ui.components.marigoldButtonColors
import com.example.ui.components.pageWidth
import com.example.ui.components.stateItems
import com.example.ui.theme.LocalParchaColors

@Composable
fun PatientDashboardScreen(
    profile: UiState<UserProfile>,
    prescriptions: UiState<List<Prescription>>,
    schedules: UiState<List<MedicationSchedule>>,
    duplicates: List<DuplicateIngredientWarning>,
    onRetryProfile: () -> Unit,
    onRetryLists: () -> Unit,
    onOpen: (AppTab) -> Unit,
    onSeeAmbulances: () -> Unit,
    accountCard: (@Composable () -> Unit)? = null,
) {
    val strings = LocalAppStrings.current
    val colors = LocalParchaColors.current
    ParchaPage {
        item {
            HomeMasthead((profile as? UiState.Success)?.data?.displayName.orEmpty()) { onOpen(AppTab.SCAN) }
        }
        // Never animated in: an emergency number has to be there at once.
        item { Call102Card(Modifier.pageWidth().padding(top = 8.dp), onSeeAmbulances) }
        if (accountCard != null) item { accountCard() }
        if (profile is UiState.Error) {
            item {
                Notice(
                    title = strings.profileFailed,
                    body = profile.message(strings),
                    tone = colors.danger,
                    actionLabel = strings.tryAgain,
                    onAction = onRetryProfile,
                    modifier = Modifier.pageWidth(),
                )
            }
        }
        if (duplicates.isNotEmpty()) item { DuplicateNotice(duplicates, Modifier.pageWidth()) }

        item {
            SectionTitle(
                strings.homeSchedule,
                Modifier.pageWidth(),
                actionLabel = strings.seeAll.takeIf { schedules.items.size > 3 },
                onAction = { onOpen(AppTab.MEDICINES) },
            )
        }
        stateItems(
            state = if (schedules is UiState.Success) UiState.Success(schedules.data.take(3)) else schedules,
            key = { it.id },
            failedTitle = { it.scheduleFailed },
            onRetry = onRetryLists,
            empty = { EmptyState(strings.noSchedules) },
        ) { ScheduleRow(it) }

        item {
            Entrance(2, Modifier.pageWidth().padding(top = 16.dp)) {
                Surface(shape = MaterialTheme.shapes.medium) {
                    Column {
                        IndexRow(
                            Icons.Rounded.LocalHospital, strings.homeHospitals, strings.homeHospitalsHint, "quick_hospitals_button",
                        ) { onOpen(AppTab.HOSPITALS) }
                        FoldLine(Modifier.padding(horizontal = 18.dp))
                        IndexRow(
                            Icons.Rounded.Description, strings.homeSlips, strings.homeSlipCount(prescriptions.items.size), "quick_meds_button",
                        ) { onOpen(AppTab.MEDICINES) }
                        FoldLine(Modifier.padding(horizontal = 18.dp))
                        IndexRow(
                            Icons.Rounded.AppRegistration, strings.homeRegister, strings.homeRegisterHint, "quick_portal_button",
                        ) { onOpen(AppTab.ACCOUNT) }
                    }
                }
            }
        }
        item {
            Column(Modifier.pageWidth().padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.copyNotAdviceTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    ListenButton(spoken(strings.copyNotAdviceTitle, strings.copyNotAdviceBody), strings.copyNotAdviceTitle)
                }
                Text(
                    strings.copyNotAdviceBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HomeMasthead(name: String, onScan: () -> Unit) {
    val strings = LocalAppStrings.current
    val colors = LocalParchaColors.current
    Surface(color = colors.inkField, contentColor = colors.onInkField, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.pageWidth().padding(top = 4.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (name.isNotBlank()) {
                        Text(
                            strings.greeting(name),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onInkFieldMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        strings.homeHeadline,
                        style = MaterialTheme.typography.displaySmall,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                SlipIllustration(Modifier.width(116.dp).height(136.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    strings.homeScanBody, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = colors.onInkFieldMuted,
                )
                ListenButton(spoken(strings.homeHeadline, strings.homeScanBody), strings.homeHeadline)
            }
            PrimaryButton(
                text = strings.homeScanAction,
                onClick = onScan,
                icon = Icons.Rounded.DocumentScanner,
                colors = marigoldButtonColors(),
                modifier = Modifier.fillMaxWidth().testTag("quick_scan_button"),
            )
        }
    }
}

@Composable
private fun IndexRow(icon: ImageVector, title: String, hint: String, tag: String, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).testTag(tag).clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 72.dp).padding(start = 18.dp, top = 12.dp, end = 6.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, contentDescription = null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(hint, style = MaterialTheme.typography.bodyMedium, color = muted)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = muted)
        }
        ListenButton(spoken(title, hint), title)
    }
}

@Composable
fun DuplicateNotice(duplicates: List<DuplicateIngredientWarning>, modifier: Modifier = Modifier) {
    val strings = LocalAppStrings.current
    val found = duplicates.joinToString("\n") { "${it.normalizedIngredient}: ${it.medicineNames.joinToString(", ")}" }
    Notice(
        title = strings.duplicateTitle,
        body = "$found\n${strings.duplicateBody}",
        tone = LocalParchaColors.current.danger,
        modifier = modifier,
    )
}
