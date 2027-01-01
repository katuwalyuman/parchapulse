package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.LocalAppLanguage
import com.example.core.LocalAppStrings
import com.example.core.UiState
import com.example.core.items
import com.example.core.medicineSpeech
import com.example.core.spoken
import com.example.data.DuplicateIngredientWarning
import com.example.data.LocalImageStore
import com.example.data.MedicationSchedule
import com.example.data.MedicineFile
import com.example.data.PackLink
import com.example.data.Prescription
import com.example.data.PrescriptionMedicine
import com.example.data.isPackOnly
import com.example.ui.components.ConfirmRemoval
import com.example.ui.components.EmptyState
import com.example.ui.components.FoldLine
import com.example.ui.components.IconAction
import com.example.ui.components.ListenButton
import com.example.ui.components.Masthead
import com.example.ui.components.MedicineUses
import com.example.ui.components.PackDetails
import com.example.ui.components.Notice
import com.example.ui.components.Paper
import com.example.ui.components.ParchaField
import com.example.ui.components.ParchaPage
import com.example.ui.components.ReadableText
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SectionTitle
import com.example.ui.components.StatusTag
import com.example.ui.components.TornSlipShape
import com.example.ui.components.pageWidth
import com.example.ui.components.stateItems
import com.example.ui.theme.DataType
import com.example.ui.theme.LocalParchaColors

private val DAY_ORDER = listOf("MORNING", "AFTERNOON", "EVENING", "NIGHT")

class PackActions(
    val onAdd: (slip: Prescription, index: Int) -> Unit,
    val onRemove: (slip: Prescription, index: Int) -> Unit,
    val onMoveToSlip: (entry: Prescription, slip: Prescription, link: PackLink) -> Unit,
    val onSavePdf: () -> Unit,
)

private fun PrescriptionMedicine.label() = name.ifBlank { activeIngredient }

@Composable
fun PrescriptionsVaultScreen(
    prescriptions: UiState<List<Prescription>>,
    schedules: UiState<List<MedicationSchedule>>,
    duplicates: List<DuplicateIngredientWarning>,
    onScan: () -> Unit,
    onDeletePrescription: (Prescription) -> Unit,
    onAddSchedule: (prescriptionId: String, medicine: PrescriptionMedicine, slots: List<String>) -> Unit,
    onDeleteSchedule: (String) -> Unit,
    onRetry: () -> Unit,
    packActions: PackActions,
) {
    val strings = LocalAppStrings.current
    var query by rememberSaveable { mutableStateOf("") }
    val saved = prescriptions.items
    val shown = remember(saved, query) { if (query.isBlank()) saved else saved.filter { MedicineFile.matches(it, query) } }
    var removingPack by rememberSaveable { mutableStateOf<String?>(null) }
    var removingPackIndex by rememberSaveable { mutableStateOf(0) }
    // Ids rather than objects, so an open dialog survives rotation.
    var removingSlip by rememberSaveable { mutableStateOf<String?>(null) }
    var removingSchedule by rememberSaveable { mutableStateOf<String?>(null) }
    var timingSlip by rememberSaveable { mutableStateOf<String?>(null) }
    var timingIndex by rememberSaveable { mutableStateOf(0) }

    ParchaPage {
        item { Masthead(strings.medicinesTitle, body = strings.timesNotGuessed) }
        if (duplicates.isNotEmpty()) item { DuplicateNotice(duplicates, Modifier.pageWidth()) }

        item { SectionTitle(strings.schedule, Modifier.pageWidth()) }
        stateItems(
            state = schedules,
            key = { "schedule_${it.id}" },
            failedTitle = { it.scheduleFailed },
            onRetry = onRetry,
            empty = { EmptyState(strings.noSchedules) },
        ) { ScheduleRow(it, onRemove = { removingSchedule = it.id }) }

        item { SectionTitle(strings.pack.fileTitle, Modifier.pageWidth(), strings.pack.usedForNote.takeIf { saved.isNotEmpty() }) }
        if (saved.isNotEmpty()) {
            item {
                Column(Modifier.pageWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ParchaField(query, { query = it }, strings.pack.search, Modifier.testTag("medicine_search"), maxLength = 80)
                    SecondaryButton(
                        strings.pack.savePdf, packActions.onSavePdf, Modifier.testTag("save_pdf_button"), Icons.Rounded.PictureAsPdf,
                    )
                }
            }
        }
        stateItems(
            state = if (prescriptions is UiState.Success) UiState.Success(shown) else prescriptions,
            key = { "slip_${it.id}" },
            failedTitle = { it.slipsFailed },
            onRetry = onRetry,
            empty = {
                if (saved.isEmpty()) {
                    EmptyState(strings.pack.fileEmpty, actionLabel = strings.homeScanAction, onAction = onScan)
                } else {
                    EmptyState(strings.pack.noMatch(query.trim()), actionLabel = strings.clearSearch, onAction = { query = "" })
                }
            },
        ) { slip ->
            val link = remember(slip, saved) { if (slip.isPackOnly) MedicineFile.findSlipFor(slip.medicines.single(), saved) else null }
            SavedSlip(
                slip,
                link = link,
                onMoveToSlip = {
                    val target = saved.firstOrNull { it.id == link?.prescriptionId }
                    if (link != null && target != null) packActions.onMoveToSlip(slip, target, link)
                },
                onAddPack = { index -> packActions.onAdd(slip, index) },
                onRemovePack = { index ->
                    removingPack = slip.id
                    removingPackIndex = index
                },
                onRemove = { removingSlip = slip.id },
                onSetTimes = { index ->
                    timingSlip = slip.id
                    timingIndex = index
                },
            )
        }
    }

    prescriptions.items.firstOrNull { it.id == removingSlip }?.let { slip ->
        ConfirmRemoval(
            if (slip.isPackOnly) strings.pack.removeTitle else strings.removeSlipTitle,
            if (slip.isPackOnly) strings.pack.removeBody else strings.removeSlipBody,
            { onDeletePrescription(slip) },
        ) { removingSlip = null }
    }
    prescriptions.items.firstOrNull { it.id == removingPack }?.let { slip ->
        ConfirmRemoval(strings.pack.removeTitle, strings.pack.removeBody, { packActions.onRemove(slip, removingPackIndex) }) {
            removingPack = null
        }
    }
    schedules.items.firstOrNull { it.id == removingSchedule }?.let { entry ->
        ConfirmRemoval(
            strings.removeScheduleTitle(entry.medicineName), strings.removeScheduleBody, { onDeleteSchedule(entry.id) },
        ) { removingSchedule = null }
    }
    prescriptions.items.firstOrNull { it.id == timingSlip }?.let { slip ->
        slip.medicines.getOrNull(timingIndex)?.let { medicine ->
            TimesDialog(
                medicine.label(),
                onSave = { slots -> onAddSchedule(slip.id, medicine, slots) },
                onDismiss = { timingSlip = null },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleRow(entry: MedicationSchedule, onRemove: (() -> Unit)? = null) {
    val strings = LocalAppStrings.current
    val slots = entry.timeSlots.sortedBy(DAY_ORDER::indexOf).map(strings::slotName)
    Paper {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(entry.medicineName, style = MaterialTheme.typography.titleLarge)
                if (entry.dosage.isNotBlank()) Text(entry.dosage, style = DataType.title)
                if (entry.activeIngredient.isNotBlank() && entry.activeIngredient != entry.medicineName) {
                    Text(
                        entry.activeIngredient,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            ListenButton(spoken(entry.medicineName, entry.dosage, slots.joinToString(), entry.instructions), entry.medicineName)
            if (onRemove != null) {
                IconAction(Icons.Rounded.Delete, strings.removeScheduleTitle(entry.medicineName), onRemove)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val colors = LocalParchaColors.current
            if (slots.isEmpty()) StatusTag(strings.noTimeChosen, colors.marigold)
            slots.forEach { StatusTag(it, colors.info) }
        }
        if (entry.instructions.isNotBlank()) Text(entry.instructions, style = MaterialTheme.typography.bodyMedium)
    }
}

/** One medicine in the file: what was written, what it is for, and its pack. */
@Composable
private fun SavedMedicine(medicine: PrescriptionMedicine) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val packName = medicine.pack?.imageName.orEmpty()
    val packPhoto = remember(packName) { LocalImageStore.loadLocalFile(context, packName) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(medicine.label(), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            ListenButton(medicineSpeech(medicine, strings, LocalAppLanguage.current), medicine.label(), large = true)
        }
        val amount = listOf(medicine.dosage, medicine.frequency, medicine.duration).filter(String::isNotBlank)
        if (amount.isNotEmpty()) Text(amount.joinToString(", "), style = DataType.title)
        if (medicine.name.isNotBlank() && medicine.activeIngredient.isNotBlank()) {
            Text(medicine.activeIngredient, style = MaterialTheme.typography.bodyLarge, color = muted)
        }
        if (medicine.instructions.isNotBlank()) Text(medicine.instructions, style = MaterialTheme.typography.bodyLarge)
    }
    if (packPhoto != null) {
        // Shown whole: a strip is long, and cropping it cuts off the printed name.
        AsyncImage(
            model = packPhoto,
            contentDescription = strings.pack.photoFor(medicine.label()),
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            modifier = Modifier.fillMaxWidth().height(140.dp),
        )
    }
    MedicineUses(medicine)
    PackDetails(medicine)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedSlip(
    slip: Prescription,
    link: PackLink?,
    onMoveToSlip: () -> Unit,
    onAddPack: (Int) -> Unit,
    onRemovePack: (Int) -> Unit,
    onRemove: () -> Unit,
    onSetTimes: (Int) -> Unit,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val photo = remember(slip.localImageName) { LocalImageStore.loadLocalFile(context, slip.localImageName) }
    val title = if (slip.isPackOnly) strings.pack.withoutSlip else slip.doctorName.ifBlank { strings.slipNoDoctor }
    val language = LocalAppLanguage.current
    val speech = remember(slip, language) {
        spoken(listOf(title, slip.prescriptionDate) + slip.medicines.map { medicineSpeech(it, strings, language) } + slip.rawNotes)
    }
    Paper(shape = TornSlipShape) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (photo != null) {
                AsyncImage(
                    model = photo,
                    contentDescription = strings.slipPhoto,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(64.dp).clip(MaterialTheme.shapes.extraSmall),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                if (slip.prescriptionDate.isNotBlank()) Text(slip.prescriptionDate, style = DataType.body, color = muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    StatusTag(strings.checkedByYou, LocalParchaColors.current.success)
                    ListenButton(speech, title)
                }
            }
            IconAction(Icons.Rounded.Delete, if (slip.isPackOnly) strings.pack.removeTitle else strings.removeSlipTitle, onRemove)
        }
        slip.medicines.forEachIndexed { index, medicine ->
            FoldLine(Modifier.padding(vertical = 4.dp))
            SavedMedicine(medicine)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SecondaryButton(strings.setTimes, { onSetTimes(index) }, icon = Icons.Rounded.Schedule)
                if (!slip.isPackOnly) {
                    SecondaryButton(
                        if (medicine.pack == null) strings.pack.addPhoto else strings.pack.changePhoto,
                        { onAddPack(index) },
                        Modifier.testTag("add_pack_${slip.id}_$index"),
                        Icons.Rounded.AddAPhoto,
                    )
                    if (medicine.pack != null) TextButton(onClick = { onRemovePack(index) }) { Text(strings.pack.removePhoto) }
                }
            }
        }
        if (link != null) {
            val name = listOf(link.doctorName.ifBlank { strings.slipNoDoctor }, link.date).filter(String::isNotBlank).joinToString(", ")
            Notice(
                strings.pack.matchesSlip(name),
                LocalParchaColors.current.info,
                actionLabel = strings.pack.keepWithSlip,
                onAction = onMoveToSlip,
            )
        }
        if (slip.rawNotes.isNotBlank()) {
            FoldLine(Modifier.padding(vertical = 4.dp))
            ReadableText(slip.rawNotes, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimesDialog(medicineName: String, onSave: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val strings = LocalAppStrings.current
    var chosen by rememberSaveable { mutableStateOf(emptyList<String>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.setTimesFor(medicineName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.timesNotGuessed, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    ListenButton(spoken(strings.setTimesFor(medicineName), strings.timesNotGuessed), strings.setTimesFor(medicineName))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DAY_ORDER.forEach { slot ->
                        FilterChip(
                            selected = slot in chosen,
                            onClick = { chosen = DAY_ORDER.filter { (it in chosen) != (it == slot) } },
                            label = { Text(strings.slotName(slot)) },
                            modifier = Modifier.testTag("slot_${slot.lowercase()}"),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(chosen)
                    onDismiss()
                },
                modifier = Modifier.testTag("save_schedule_button"),
            ) { Text(strings.addToSchedule) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } },
    )
}
