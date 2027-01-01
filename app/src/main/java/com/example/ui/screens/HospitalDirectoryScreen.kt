package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.core.GpsPlace
import com.example.core.LocalAppStrings
import com.example.core.PackStrings
import com.example.core.UiState
import com.example.core.items
import com.example.core.openHospitalInMaps
import com.example.core.openRouteToHospital
import com.example.core.rememberPhoneGps
import com.example.core.spoken
import com.example.data.BiratnagarHospitals
import com.example.data.Hospital
import com.example.data.HospitalKind
import com.example.data.HospitalListing
import com.example.data.nearestFirst
import com.example.data.toSuggest
import com.example.ui.components.CallButton
import com.example.ui.components.EmptyState
import com.example.ui.components.IconAction
import com.example.ui.components.ListenButton
import com.example.ui.components.Masthead
import com.example.ui.components.Notice
import com.example.ui.components.Paper
import com.example.ui.components.ParchaPage
import com.example.ui.components.ReadableText
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SectionTitle
import com.example.ui.components.StatusTag
import com.example.ui.components.pageWidth
import com.example.ui.theme.DataType
import com.example.ui.theme.LocalParchaColors

private fun HospitalKind.label(strings: PackStrings): String = when (this) {
    HospitalKind.GENERAL -> strings.kindGeneral
    HospitalKind.EYE -> strings.kindEye
    HospitalKind.CHILDREN -> strings.kindChildren
    HospitalKind.KIDNEY -> strings.kindKidney
    HospitalKind.TUBERCULOSIS -> strings.kindTuberculosis
    HospitalKind.BRAIN -> strings.kindBrain
}

/** What kind of help it gives. A hospital that joined through the app lists its own departments. */
private fun HospitalListing.about(strings: PackStrings): String =
    hospital.departments.joinToString(", ").ifBlank { if (joined) "" else kind.label(strings) }

private fun HospitalListing.matches(query: String, strings: PackStrings): Boolean = query.isBlank() ||
    listOf(hospital.name, hospital.city, hospital.address, about(strings)).any { it.contains(query.trim(), ignoreCase = true) }

private val Hospital.fullAddress: String
    get() = listOf(address, city).filter(String::isNotBlank).joinToString(", ")

private val Hospital.bestPhone: String
    get() = emergencyPhone.ifBlank { phone }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HospitalDirectoryScreen(
    joined: UiState<List<Hospital>>,
    samples: List<Hospital>,
    onRetry: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val pack = strings.pack
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val gps = rememberPhoneGps()
    val place = gps.place as? GpsPlace.Found
    var query by rememberSaveable { mutableStateOf("") }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val nearby = remember(joined, place) {
        BiratnagarHospitals.withJoined(joined.items).nearestFirst(place?.latitude, place?.longitude)
    }
    val shown = nearby.filter { it.listing.matches(query, pack) }
    val shownSamples = samples.map { HospitalListing(it) }.filter { it.matches(query, pack) }

    ParchaPage {
        item { Masthead(strings.hospitalsTitle, body = strings.hospitalsNote) }
        item { NearestHospitalCard(gps, nearby.toSuggest(), Modifier.pageWidth().padding(top = 4.dp)) }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(80) },
                label = { Text(strings.searchHospitals) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    Row {
                        ListenButton(query.ifBlank { strings.searchHospitals }, strings.searchHospitals)
                        if (query.isNotEmpty()) IconAction(Icons.Rounded.Close, strings.clearSearch, { query = "" })
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.pageWidth().padding(top = 4.dp).testTag("hospital_search_input"),
            )
        }
        if (shown.isEmpty() && shownSamples.isEmpty()) {
            item {
                EmptyState(
                    strings.noHospitalMatch(query.trim()), Modifier.pageWidth(), strings.clearSearch, onAction = { query = "" },
                )
            }
            return@ParchaPage
        }

        if (shown.isNotEmpty()) {
            item { SectionTitle(pack.allHospitals, Modifier.pageWidth(), if (place != null) pack.listNearest else pack.listSaved) }
            items(shown, key = { it.listing.hospital.id }) { (listing, meters) ->
                HospitalRow(
                    listing = listing,
                    distance = if (place == null) null else meters?.let { distanceText(it, pack) } ?: pack.distanceUnknown,
                    onOpen = { openHospitalInMaps(context, listing.hospital, strings) },
                    modifier = Modifier.animateItem().pageWidth(),
                    onDetails = if (listing.joined) ({ openId = listing.hospital.id }) else null,
                )
            }
        }
        if (joined is UiState.Error) {
            item {
                Notice(
                    title = pack.joinedFailed,
                    body = joined.message(strings),
                    tone = LocalParchaColors.current.info,
                    actionLabel = strings.tryAgain,
                    onAction = onRetry,
                    modifier = Modifier.pageWidth(),
                )
            }
        }
        item { ReadableText(pack.hospitalSources, Modifier.pageWidth(), MaterialTheme.typography.bodySmall) }

        if (shownSamples.isNotEmpty()) {
            item { SectionTitle(strings.demoHospitals, Modifier.pageWidth(), strings.demoHospitalsNote) }
            items(shownSamples, key = { it.hospital.id }) {
                HospitalRow(it, null, onOpen = { openId = it.hospital.id }, modifier = Modifier.pageWidth())
            }
        }
    }

    (joined.items + samples).firstOrNull { it.id == openId }?.let { hospital ->
        ModalBottomSheet(onDismissRequest = { openId = null }, containerColor = MaterialTheme.colorScheme.surface) {
            HospitalDetails(hospital)
        }
    }
}

@Composable
private fun HospitalRow(
    listing: HospitalListing,
    distance: String?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    onDetails: (() -> Unit)? = null,
) {
    val strings = LocalAppStrings.current
    val hospital = listing.hospital
    val about = listing.about(strings.pack)
    val emergency = if (listing.emergency24h) strings.pack.emergency24h else null
    val phone = hospital.bestPhone.ifBlank { strings.pack.noPhone }
    Paper(modifier, onClick = onOpen) {
        HospitalHeading(
            hospital,
            MaterialTheme.typography.titleLarge,
            spoken(hospital.name, distance, about, emergency, hospital.fullAddress, hospital.hours, phone),
            emergency,
        )
        if (distance != null) {
            Text(distance, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        if (about.isNotBlank()) Text(about, style = MaterialTheme.typography.bodyLarge)
        Text(
            listOf(hospital.fullAddress, hospital.hours).filter(String::isNotBlank).joinToString(", "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(phone, style = if (hospital.bestPhone.isBlank()) MaterialTheme.typography.bodyMedium else DataType.body)
        ContactButtons(hospital, onDetails)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HospitalHeading(hospital: Hospital, style: TextStyle, speech: String, emergency: String? = null) {
    val strings = LocalAppStrings.current
    val colors = LocalParchaColors.current
    val demo = if (hospital.demoData) strings.demo else null
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            Modifier.weight(1f).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(hospital.name, style = style)
            if (demo != null) StatusTag(demo, colors.marigold)
            if (emergency != null) StatusTag(emergency, colors.info)
        }
        ListenButton(spoken(demo, speech), hospital.name)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactButtons(hospital: Hospital, onDetails: (() -> Unit)? = null) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (hospital.bestPhone.isNotBlank()) CallButton(hospital.bestPhone)
        SecondaryButton(strings.directions, { openRouteToHospital(context, hospital, strings) }, icon = Icons.Rounded.Directions)
        if (onDetails != null) SecondaryButton(strings.pack.details, onDetails)
    }
}

@Composable
private fun HospitalDetails(hospital: Hospital) {
    val strings = LocalAppStrings.current
    val departments = hospital.departments.joinToString(", ")
    fun line(label: String, value: String) = "$label: ${value.ifBlank { strings.notListed }}"
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        HospitalHeading(
            hospital,
            MaterialTheme.typography.headlineMedium,
            spoken(
                hospital.name,
                hospital.description,
                line(strings.address, hospital.fullAddress),
                line(strings.openingHours, hospital.hours),
                line(strings.departments, departments),
            ),
        )
        Text(strings.licence(hospital.licenseNumber), style = MaterialTheme.typography.bodyMedium)
        if (hospital.description.isNotBlank()) Text(hospital.description, style = MaterialTheme.typography.bodyLarge)
        Detail(strings.address, hospital.fullAddress)
        Detail(strings.openingHours, hospital.hours)
        Detail(strings.departments, departments)
        ContactButtons(hospital)
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value.ifBlank { LocalAppStrings.current.notListed }, style = MaterialTheme.typography.bodyLarge)
    }
}
