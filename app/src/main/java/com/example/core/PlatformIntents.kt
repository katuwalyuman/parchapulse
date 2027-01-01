package com.example.core

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import com.example.data.Hospital

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun dialPhoneNumber(context: Context, rawPhone: String, strings: AppStrings) {
    val sanitized = rawPhone.trim().filter { it.isDigit() || it == '+' }
    if (sanitized.isEmpty()) {
        Toast.makeText(context, strings.noPhoneNumber, Toast.LENGTH_LONG).show()
        return
    }
    try {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$sanitized")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, strings.noDialer(sanitized), Toast.LENGTH_LONG).show()
    }
}

/** Shows a hospital in Google Maps. One without a position is searched for by its name and address. */
fun openHospitalInMaps(context: Context, hospital: Hospital, strings: AppStrings) {
    val exact = hospital.position()
    val words = hospital.mapWords()
    val place = if (exact != null) {
        // A bracket inside the name would end the label early.
        "geo:$exact?q=$exact(${Uri.encode(hospital.name.replace('(', ' ').replace(')', ' ').trim())})"
    } else {
        "geo:0,0?q=$words"
    }
    openMaps(context, strings, place, "https://www.google.com/maps/search/?api=1&query=${exact ?: words}")
}

/** Shows the way to a hospital. Google Maps starts from where the phone is. */
fun openRouteToHospital(context: Context, hospital: Hospital, strings: AppStrings) {
    val route = "https://www.google.com/maps/dir/?api=1&destination=${hospital.position() ?: hospital.mapWords()}"
    openMaps(context, strings, route, route)
}

private fun Hospital.position(): String? = latitude?.let { north -> longitude?.let { east -> "$north,$east" } }

private fun Hospital.mapWords(): String =
    Uri.encode(listOf(name, address, city).filter(String::isNotBlank).joinToString(", "))

/** Shows the hospitals around the user. Google Maps searches near the phone's own location. */
fun openNearestHospitals(context: Context, strings: AppStrings) =
    openMaps(context, strings, "geo:0,0?q=hospital", "https://www.google.com/maps/search/?api=1&query=hospital")

/** Tries Google Maps first, then any other maps app, then the browser. */
private fun openMaps(context: Context, strings: AppStrings, place: String, web: String) {
    val ways = listOf(
        Intent(Intent.ACTION_VIEW, Uri.parse(place)).setPackage("com.google.android.apps.maps"),
        Intent(Intent.ACTION_VIEW, Uri.parse(place)),
        Intent(Intent.ACTION_VIEW, Uri.parse(web)),
    )
    if (ways.none { opens(context, it) }) Toast.makeText(context, strings.noMapsApp, Toast.LENGTH_LONG).show()
}

fun openLocationSettings(context: Context) {
    opens(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
}

/** The phone's page for this app, where a refused permission can be allowed again. */
fun openAppSettings(context: Context) {
    opens(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
}

private fun opens(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: Exception) {
    false
}
