package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.LocalAppLanguage
import com.example.core.LocalAppStrings
import com.example.core.UiState
import com.example.core.UserMessage
import com.example.core.medicineSpeech
import com.example.core.spoken
import com.example.data.DuplicateIngredientWarning
import com.example.data.LocalImageStore
import com.example.data.MedicinePack
import com.example.data.PackLink
import com.example.data.PhotoKind
import com.example.data.Prescription
import com.example.data.PrescriptionMedicine
import com.example.ui.components.FramingGuide
import com.example.ui.components.IconAction
import com.example.ui.components.ListenButton
import com.example.ui.components.Masthead
import com.example.ui.components.MedicineUses
import com.example.ui.components.Notice
import com.example.ui.components.Paper
import com.example.ui.components.ParchaField
import com.example.ui.components.ParchaPage
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReadableText
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SectionTitle
import com.example.ui.components.StatusTag
import com.example.ui.components.TornSlipShape
import com.example.ui.components.pageWidth
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LocalParchaColors
import com.example.viewmodel.ReviewDraft
import com.example.viewmodel.SLIP_CARD
import com.example.viewmodel.ScannerViewModel

private const val MAX_MEDICINES = 30

class ScanActions(
    val onTakePhoto: () -> Unit,
    val onChoosePhoto: () -> Unit,
    val onRead: () -> Unit,
    val onType: () -> Unit,
    val onDetails: (doctor: String?, date: String?, notes: String?) -> Unit,
    val onMedicine: (Int, PrescriptionMedicine) -> Unit,
    val onAddMedicine: () -> Unit,
    val onRemoveMedicine: (Int) -> Unit,
    val onSave: () -> Unit,
    val onKind: (PhotoKind) -> Unit = {},
    val onKeepWithSlip: (Boolean) -> Unit = {},
    val onShowAll: (Int) -> Unit = {},
)

@Composable
fun PrescriptionScannerScreen(
    viewModel: ScannerViewModel,
    saved: List<Prescription>,
    onSaved: (UserMessage) -> Unit,
    onMessage: (UserMessage) -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val imageName by viewModel.imageName.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val saveState by viewModel.saveState.collectAsStateWithLifecycle()
    val duplicates by viewModel.duplicates.collectAsStateWithLifecycle()

    val kind by viewModel.kind.collectAsStateWithLifecycle()
    val turn by viewModel.turn.collectAsStateWithLifecycle()
    val packLink by viewModel.packLink.collectAsStateWithLifecycle()
    val keepWithSlip by viewModel.keepWithSlip.collectAsStateWithLifecycle()

    LaunchedEffect(saved) { viewModel.refresh(saved) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.savePickedImage(context, uri)
    }
    // Saved, because Android may close this app while the camera is open.
    var pendingPhoto by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        pendingPhoto?.takeIf { taken }?.let { viewModel.savePickedImage(context, it) }
        pendingPhoto = null
    }

    ScanContent(
        imageName = imageName,
        draft = draft,
        scanState = scanState,
        saveState = saveState,
        duplicates = duplicates,
        kind = kind,
        turn = turn,
        packLink = packLink,
        keepWithSlip = keepWithSlip,
        actions = ScanActions(
            onTakePhoto = {
                try {
                    val uri = LocalImageStore.createCameraCaptureUri(context)
                    pendingPhoto = uri
                    camera.launch(uri)
                } catch (_: ActivityNotFoundException) {
                    pendingPhoto = null
                    onMessage { it.noCameraApp }
                }
            },
            onChoosePhoto = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onRead = { viewModel.readPhoto(context, saved) },
            onType = { viewModel.startManualEntry(saved) },
            onDetails = viewModel::updateDetails,
            onMedicine = { index, medicine -> viewModel.updateMedicine(index, medicine, saved) },
            onAddMedicine = { viewModel.addMedicine(saved) },
            onRemoveMedicine = { viewModel.removeMedicine(it, saved) },
            onSave = { viewModel.confirmAndSave(context, strings, saved, onSaved) },
            onKind = { viewModel.chooseKind(it, saved) },
            onKeepWithSlip = { viewModel.setKeepWithSlip(it, saved) },
            onShowAll = viewModel::showAllFields,
        ),
    )
}

@Composable
fun ScanContent(
    imageName: String,
    draft: ReviewDraft?,
    scanState: UiState<Unit>,
    saveState: UiState<Unit>,
    duplicates: List<DuplicateIngredientWarning>,
    actions: ScanActions,
    kind: PhotoKind = PhotoKind.SLIP,
    turn: Int = 0,
    packLink: PackLink? = null,
    keepWithSlip: Boolean = true,
) {
    val strings = LocalAppStrings.current
    val reading = scanState is UiState.Loading
    val isPack = draft?.isPack ?: (kind == PhotoKind.PACK)
    if (reading) KeepScreenOn()
    val showLink = packLink != null && draft?.isPack != true

    val list = rememberLazyListState()
    val still = rememberReducedMotion()
    var wasReading by remember { mutableStateOf(reading) }
    LaunchedEffect(reading) {
        if (wasReading && !reading && draft != null && scanState !is UiState.Error) {
            // The result starts below the photo, where a phone screen ends. Before it come the title, the choice,
            // the photo, its buttons and the read button.
            val result = if (showLink) 6 else 5
            if (still) list.scrollToItem(result) else list.animateScrollToItem(result)
        }
        wasReading = reading
    }

    ParchaPage(state = list) {
        item { Masthead(strings.scanTitle, body = strings.scanHint) }
        item { KindChoice(kind, enabled = !reading, actions.onKind, Modifier.pageWidth()) }
        if (packLink != null && showLink) {
            item {
                Notice(
                    title = strings.pack.photoFor(packLink.medicine.name.ifBlank { packLink.medicine.activeIngredient }),
                    body = packLink.slipLine(),
                    tone = LocalParchaColors.current.info,
                    actionLabel = strings.cancel,
                    onAction = { actions.onKind(PhotoKind.SLIP) },
                    modifier = Modifier.pageWidth(),
                )
            }
        }
        item { PhotoBlock(imageName, isPack, Modifier.pageWidth()) }
        item { PhotoButtons(imageName.isNotBlank(), enabled = !reading, actions, Modifier.pageWidth()) }
        if (scanState is UiState.Error) {
            item {
                Notice(
                    title = strings.scanFailed,
                    body = scanState.message(strings),
                    tone = LocalParchaColors.current.danger,
                    actionLabel = strings.tryAgain.takeIf { imageName.isNotBlank() },
                    onAction = actions.onRead,
                    modifier = Modifier.pageWidth().semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        if (reading) {
            item { ReadingProgress(kind, turn, Modifier.pageWidth()) }
        } else if (imageName.isNotBlank() && scanState !is UiState.Error) {
            item { ReadButton(kind, isMain = draft == null, actions.onRead, Modifier.pageWidth()) }
        }
        if (draft == null) {
            item {
                TextButton(actions.onType, Modifier.pageWidth().testTag("manual_rx_button")) { Text(strings.typeInstead) }
            }
        } else if (!reading) {
            reviewItems(draft, saveState, duplicates, packLink, keepWithSlip, actions)
        }
    }
}

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
private fun PackLink.slipLine(): String =
    listOf(medicine.dosage, doctorName.ifBlank { LocalAppStrings.current.slipNoDoctor }, date).filter(String::isNotBlank).joinToString(", ")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KindChoice(kind: PhotoKind, enabled: Boolean, onKind: (PhotoKind) -> Unit, modifier: Modifier) {
    val strings = LocalAppStrings.current
    Column(modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(strings.pack.kindQuestion, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            ListenButton(spoken(strings.pack.kindQuestion, strings.pack.kindSlip, strings.pack.kindPack), strings.pack.kindQuestion)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(PhotoKind.SLIP to strings.pack.kindSlip, PhotoKind.PACK to strings.pack.kindPack).forEach { (option, label) ->
                FilterChip(
                    selected = kind == option,
                    onClick = { onKind(option) },
                    label = { Text(label, style = MaterialTheme.typography.titleSmall) },
                    enabled = enabled,
                    modifier = Modifier.testTag("kind_${option.name.lowercase()}"),
                )
            }
        }
    }
}

@Composable
private fun PhotoBlock(imageName: String, isPack: Boolean, modifier: Modifier) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val file = remember(imageName) { LocalImageStore.loadLocalFile(context, imageName) }
    Paper(modifier) {
        if (file == null) {
            // Low enough that the photo buttons below are in view on a small phone.
            FramingGuide(isPack, Modifier.fillMaxWidth().height(120.dp))
            ReadableText(if (isPack) strings.pack.noPhoto else strings.scanNoPhoto, color = LocalContentColor.current)
        } else {
            AsyncImage(
                model = file,
                contentDescription = if (isPack) strings.pack.photo else strings.slipPhoto,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 380.dp).clip(MaterialTheme.shapes.extraSmall),
            )
            ReadableText(strings.photoOnPhone, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhotoButtons(hasPhoto: Boolean, enabled: Boolean, actions: ScanActions, modifier: Modifier) {
    val strings = LocalAppStrings.current
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        val cameraTag = Modifier.testTag("camera_capture_button")
        if (hasPhoto) {
            SecondaryButton(strings.takePhoto, actions.onTakePhoto, cameraTag, Icons.Rounded.PhotoCamera, enabled)
        } else {
            PrimaryButton(strings.takePhoto, actions.onTakePhoto, cameraTag, Icons.Rounded.PhotoCamera, enabled)
        }
        SecondaryButton(
            strings.choosePhoto, actions.onChoosePhoto, Modifier.testTag("gallery_pick_button"), Icons.Rounded.PhotoLibrary, enabled,
        )
    }
}

@Composable
private fun ReadButton(kind: PhotoKind, isMain: Boolean, onRead: () -> Unit, modifier: Modifier) {
    val strings = LocalAppStrings.current
    val text = if (kind == PhotoKind.PACK) strings.pack.read else strings.readSlip
    val tagged = modifier.testTag("extract_rx_button")
    if (isMain) {
        PrimaryButton(text, onRead, tagged, Icons.Rounded.DocumentScanner)
    } else {
        SecondaryButton(text, onRead, tagged, Icons.Rounded.DocumentScanner)
    }
}

@Composable
private fun ReadingProgress(kind: PhotoKind, turn: Int, modifier: Modifier) {
    val strings = LocalAppStrings.current
    val title = if (kind == PhotoKind.PACK) strings.pack.reading else strings.readingSlip
    val turned = if (turn > 0) strings.pack.turned(turn + 1) else null
    Paper(modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            ListenButton(spoken(title, turned, strings.readingHint), title)
        }
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 4.dp))
        if (turned != null) Text(turned, style = MaterialTheme.typography.bodyLarge)
        Text(strings.readingHint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun LazyListScope.reviewItems(
    draft: ReviewDraft,
    saveState: UiState<Unit>,
    duplicates: List<DuplicateIngredientWarning>,
    packLink: PackLink?,
    keepWithSlip: Boolean,
    actions: ScanActions,
) {
    item {
        val strings = LocalAppStrings.current
        SectionTitle(
            if (draft.isPack) strings.pack.checkTitle else strings.reviewTitle,
            Modifier.pageWidth(),
            if (draft.isPack) strings.pack.checkBody else strings.reviewBody,
        )
    }
    if (!draft.isPack) item {
        val strings = LocalAppStrings.current
        val foundOnly = SLIP_CARD in draft.foundOnly
        Paper(Modifier.pageWidth()) {
            Found(draft.doctorName, foundOnly) {
                ParchaField(
                    draft.doctorName, { actions.onDetails(it, null, null) }, strings.doctorName,
                    capitalization = KeyboardCapitalization.Words, maxLength = 120,
                )
            }
            Found(draft.prescriptionDate, foundOnly) {
                ParchaField(draft.prescriptionDate, { actions.onDetails(null, it, null) }, strings.slipDate, maxLength = 40)
            }
            Found(draft.rawNotes, foundOnly) {
                ParchaField(draft.rawNotes, { actions.onDetails(null, null, it) }, strings.notes, minLines = 2, maxLength = 2000)
            }
            if (foundOnly && listOf(draft.doctorName, draft.prescriptionDate, draft.rawNotes).any(String::isBlank)) {
                AddMissing(strings.pack.addSlipDetails) { actions.onShowAll(SLIP_CARD) }
            }
        }
    }
    items(draft.medicines.size) { index ->
        // Removing a card moves the next one into its place, which must not take over its open fields.
        key(draft.medicines.size) {
            MedicineEditor(
                number = index + 1,
                medicine = draft.medicines[index],
                canRemove = draft.medicines.size > 1,
                foundOnly = index in draft.foundOnly,
                onShowAll = { actions.onShowAll(index) },
                onChange = { actions.onMedicine(index, it) },
                onRemove = { actions.onRemoveMedicine(index) },
                modifier = Modifier.pageWidth(),
            )
        }
    }
    item {
        ReadableText(LocalAppStrings.current.pack.usedForNote, Modifier.pageWidth(), MaterialTheme.typography.bodyMedium)
    }
    if (packLink != null && draft.isPack) {
        item { SlipLink(packLink, keepWithSlip, actions.onKeepWithSlip, Modifier.pageWidth()) }
    }
    if (!draft.isPack) item {
        SecondaryButton(
            LocalAppStrings.current.addMedicine,
            actions.onAddMedicine,
            Modifier.pageWidth(),
            Icons.Rounded.Add,
            enabled = draft.medicines.size < MAX_MEDICINES,
        )
    }
    if (duplicates.isNotEmpty()) item { DuplicateNotice(duplicates, Modifier.pageWidth()) }
    if (saveState is UiState.Error) {
        item {
            val strings = LocalAppStrings.current
            Notice(
                saveState.message(strings),
                LocalParchaColors.current.danger,
                Modifier.pageWidth().semantics { liveRegion = LiveRegionMode.Polite },
                title = if (draft.isPack) strings.pack.notSaved else strings.slipNotSaved,
            )
        }
    }
    item {
        val strings = LocalAppStrings.current
        val saving = saveState is UiState.Loading
        PrimaryButton(
            text = when {
                draft.isPack -> if (saving) strings.pack.saving else strings.pack.save
                else -> if (saving) strings.savingSlip else strings.saveSlip
            },
            onClick = actions.onSave,
            busy = saving,
            modifier = Modifier.pageWidth().testTag("confirm_save_rx_button"),
        )
    }
}

@Composable
private fun SlipLink(link: PackLink, keep: Boolean, onKeep: (Boolean) -> Unit, modifier: Modifier) {
    val strings = LocalAppStrings.current
    val slip = link.medicine.name.ifBlank { link.medicine.activeIngredient } + ", " + link.slipLine()
    Paper(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .toggleable(keep, role = Role.Checkbox, onValueChange = onKeep)
                    .testTag("keep_with_slip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Checkbox(keep, onCheckedChange = null)
                Column(Modifier.weight(1f)) {
                    Text(strings.pack.keepWithSlip, style = MaterialTheme.typography.titleMedium)
                    Text(slip, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            ListenButton(spoken(strings.pack.keepWithSlip, slip), strings.pack.keepWithSlip)
        }
        if (keep && !link.isSameMedicine) Notice(strings.pack.differs, LocalParchaColors.current.danger)
    }
}

/** One detail of a card. Left out if the photo did not show it, but kept while the user is correcting it. */
@Composable
private fun Found(value: String, foundOnly: Boolean, field: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    if (!foundOnly || value.isNotBlank()) shown = true
    if (shown) field()
}

@Composable
private fun AddMissing(text: String, onClick: () -> Unit) {
    TextButton(onClick) {
        Icon(Icons.Rounded.Add, contentDescription = null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedicineEditor(
    number: Int,
    medicine: PrescriptionMedicine,
    canRemove: Boolean,
    foundOnly: Boolean,
    onShowAll: () -> Unit,
    onChange: (PrescriptionMedicine) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier,
) {
    val strings = LocalAppStrings.current
    val colors = LocalParchaColors.current
    val pack = medicine.pack
    val isNamed = medicine.name.isNotBlank() || medicine.activeIngredient.isNotBlank()
    Paper(modifier, shape = TornSlipShape) {
        Row(
            Modifier.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val title = if (pack == null) strings.medicineNumber(number) else strings.pack.kindPack
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                when (medicine.uncertainty.uppercase()) {
                    "HIGH" -> StatusTag(strings.hardToRead, colors.danger)
                    "MEDIUM" -> StatusTag(strings.compareLine, colors.marigold)
                }
            }
            if (canRemove) IconAction(Icons.Rounded.Delete, strings.removeMedicine(number), onRemove)
            if (isNamed) ListenButton(medicineSpeech(medicine, strings, LocalAppLanguage.current), title, large = true)
        }
        // A medicine cannot be saved without a name or an ingredient, so one of the two is always shown.
        Found(medicine.name, foundOnly && medicine.activeIngredient.isNotBlank()) {
            ParchaField(
                medicine.name, { onChange(medicine.copy(name = it)) }, strings.medicineName, maxLength = 160, large = true,
            )
        }
        if (isNamed) MedicineUses(medicine)
        Found(medicine.activeIngredient, foundOnly) {
            ParchaField(
                medicine.activeIngredient, { onChange(medicine.copy(activeIngredient = it)) }, strings.activeIngredient, maxLength = 200,
            )
        }
        if (pack == null) SlipFields(medicine, foundOnly, onChange) else PackFields(medicine, pack, foundOnly, onChange)
        val details = if (pack == null) {
            listOf(medicine.dosage, medicine.frequency, medicine.duration, medicine.instructions)
        } else {
            listOf(medicine.dosage, pack.form, pack.maker, pack.batch, pack.expiry)
        }
        if (foundOnly && (details + medicine.name + medicine.activeIngredient).any(String::isBlank)) {
            AddMissing(strings.pack.addMissing, onShowAll)
        }
    }
}

@Composable
private fun SlipFields(medicine: PrescriptionMedicine, foundOnly: Boolean, onChange: (PrescriptionMedicine) -> Unit) {
    val strings = LocalAppStrings.current
    Found(medicine.dosage, foundOnly) {
        ParchaField(medicine.dosage, { onChange(medicine.copy(dosage = it)) }, strings.dose, maxLength = 100)
    }
    Found(medicine.frequency, foundOnly) {
        ParchaField(medicine.frequency, { onChange(medicine.copy(frequency = it)) }, strings.howOften, maxLength = 120)
    }
    Found(medicine.duration, foundOnly) {
        ParchaField(medicine.duration, { onChange(medicine.copy(duration = it)) }, strings.howLong, maxLength = 100)
    }
    Found(medicine.instructions, foundOnly) {
        ParchaField(medicine.instructions, { onChange(medicine.copy(instructions = it)) }, strings.instructions, minLines = 2)
    }
}

@Composable
private fun PackFields(
    medicine: PrescriptionMedicine,
    pack: MedicinePack,
    foundOnly: Boolean,
    onChange: (PrescriptionMedicine) -> Unit,
) {
    val strings = LocalAppStrings.current.pack
    fun change(updated: MedicinePack) = onChange(medicine.copy(pack = updated))
    Found(medicine.dosage, foundOnly) {
        ParchaField(
            medicine.dosage, { onChange(medicine.copy(dosage = it, pack = pack.copy(strength = it))) }, strings.strength, maxLength = 100,
        )
    }
    Found(pack.form, foundOnly) { ParchaField(pack.form, { change(pack.copy(form = it)) }, strings.form, maxLength = 60) }
    Found(pack.maker, foundOnly) { ParchaField(pack.maker, { change(pack.copy(maker = it)) }, strings.maker, maxLength = 120) }
    Found(pack.batch, foundOnly) { ParchaField(pack.batch, { change(pack.copy(batch = it)) }, strings.batch, maxLength = 40) }
    Found(pack.expiry, foundOnly) { ParchaField(pack.expiry, { change(pack.copy(expiry = it)) }, strings.expiry, maxLength = 40) }
}
