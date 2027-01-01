package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import com.example.core.GpsPlace
import com.example.core.LocalAppStrings
import com.example.core.PackStrings
import com.example.core.PhoneGps
import com.example.core.findActivity
import com.example.core.openAppSettings
import com.example.core.openHospitalInMaps
import com.example.core.openLocationSettings
import com.example.core.openNearestHospitals
import com.example.core.spoken
import com.example.data.NearbyHospital
import com.example.ui.components.CallButton
import com.example.ui.components.ListenButton
import com.example.ui.components.Paper
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.theme.LocalParchaColors
import java.util.Locale
import kotlin.math.roundToInt

/** Farther than this from every hospital in the list, the user is in another town. */
private const val FAR_METERS = 30_000f

internal fun distanceText(meters: Float, strings: PackStrings): String = when {
    meters < 975 -> strings.metersAway(((meters / 50).roundToInt().coerceAtLeast(1) * 50).toString())
    meters < 9_950 -> strings.kmAway(String.format(Locale.ROOT, "%.1f", meters / 1000))
    else -> strings.kmAway((meters / 1000).roundToInt().toString())
}

/** Uses the phone's GPS to suggest the nearest hospital, and says what to do while it cannot. */
@Composable
internal fun NearestHospitalCard(gps: PhoneGps, nearest: NearbyHospital?, modifier: Modifier = Modifier) {
    val strings = LocalAppStrings.current
    val pack = strings.pack
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        refused = answers[Manifest.permission.ACCESS_FINE_LOCATION] != true
        // Android no longer shows the question once it was refused twice. Only its settings page can change that.
        blocked = refused && context.findActivity()
            ?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.ACCESS_FINE_LOCATION) } != true
        gps.start()
    }
    val place = gps.place
    val suggested = nearest?.takeIf { place is GpsPlace.Found && it.meters != null && it.meters < FAR_METERS }
    val about = suggested?.let { spoken(it.listing.hospital.name, distanceText(it.meters!!, pack), it.listing.hospital.address) }
        ?: when (place) {
            GpsPlace.NotAllowed -> if (refused) pack.gpsRefused else pack.gpsAsk
            GpsPlace.Off -> pack.gpsOff
            GpsPlace.Finding -> pack.gpsFinding
            GpsPlace.NotFound -> pack.gpsNotFound
            is GpsPlace.Found -> pack.farAway
        }

    Paper(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.LocationOn, contentDescription = null, Modifier.size(40.dp), tint = LocalParchaColors.current.danger.solid)
            Text(pack.nearestTitle, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            ListenButton(spoken(pack.nearestTitle, about), pack.nearestTitle)
        }
        if (suggested != null) {
            val hospital = suggested.listing.hospital
            Text(
                hospital.name,
                Modifier.testTag("nearest_hospital_name").semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                distanceText(suggested.meters!!, pack),
                Modifier.testTag("nearest_hospital_distance"),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(hospital.address, style = MaterialTheme.typography.bodyLarge)
            PrimaryButton(
                pack.openInMaps,
                { openHospitalInMaps(context, hospital, strings) },
                Modifier.fillMaxWidth().testTag("open_nearest_button"),
                Icons.Rounded.Map,
            )
            val phone = hospital.emergencyPhone.ifBlank { hospital.phone }
            if (phone.isNotBlank()) CallButton(phone, Modifier.fillMaxWidth())
        } else if (place == GpsPlace.Finding) {
            PrimaryButton(pack.gpsFinding, {}, Modifier.fillMaxWidth(), busy = true)
        } else {
            Text(about, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge)
            val askForLocation = {
                ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            val step: Pair<String, () -> Unit>? = when (place) {
                GpsPlace.NotAllowed -> when {
                    !refused -> pack.gpsUse to askForLocation
                    blocked -> pack.gpsAllow to { openAppSettings(context) }
                    else -> pack.gpsAllow to askForLocation
                }
                GpsPlace.Off -> pack.gpsTurnOn to { openLocationSettings(context) }
                else -> null
            }
            if (step != null) {
                PrimaryButton(step.first, step.second, Modifier.fillMaxWidth().testTag("use_location_button"), Icons.Rounded.MyLocation)
            }
        }
        SecondaryButton(
            pack.moreInMaps,
            { openNearestHospitals(context, strings) },
            Modifier.fillMaxWidth().testTag("nearest_hospitals_button"),
            Icons.Rounded.Map,
        )
    }
}
