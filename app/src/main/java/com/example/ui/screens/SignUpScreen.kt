package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AirportShuttle
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.core.Account
import com.example.core.AccountKind
import com.example.core.LocalAppStrings
import com.example.core.SignUpStrings
import com.example.core.spoken
import com.example.data.Ambulance
import com.example.data.Hospital
import com.example.ui.components.Call102Card
import com.example.ui.components.FoldLine
import com.example.ui.components.IconAction
import com.example.ui.components.LanguageButton
import com.example.ui.components.ListenButton
import com.example.ui.components.Masthead
import com.example.ui.components.Paper
import com.example.ui.components.ParchaField
import com.example.ui.components.ParchaPage
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReadableText
import com.example.ui.components.ReviewStatusTag
import com.example.ui.components.SecondaryButton
import com.example.ui.components.pageWidth
import com.example.ui.theme.DataType
import com.example.ui.theme.LocalParchaColors
import com.example.viewmodel.DriverForm
import com.example.viewmodel.HospitalForm
import com.example.viewmodel.UserForm
import com.example.viewmodel.isFilled

private val AccountKind.icon: ImageVector
    get() = when (this) {
        AccountKind.USER -> Icons.Rounded.Person
        AccountKind.HOSPITAL -> Icons.Rounded.LocalHospital
        AccountKind.DRIVER -> Icons.Rounded.AirportShuttle
    }

private fun SignUpStrings.name(kind: AccountKind) = when (kind) {
    AccountKind.USER -> user
    AccountKind.HOSPITAL -> hospital
    AccountKind.DRIVER -> driver
}

private fun SignUpStrings.hint(kind: AccountKind) = when (kind) {
    AccountKind.USER -> userHint
    AccountKind.HOSPITAL -> hospitalHint
    AccountKind.DRIVER -> driverHint
}

/** The three accounts to choose from, on the front screen and again at sign-up. */
@Composable
fun AccountKindChoice(
    selected: AccountKind,
    onSelect: (AccountKind) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val strings = LocalAppStrings.current.signUp
    Surface(modifier, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.selectableGroup()) {
            Row(
                Modifier.padding(start = 18.dp, end = 6.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(strings.chooseTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                ListenButton(strings.chooseTitle, strings.chooseTitle)
            }
            AccountKind.entries.forEachIndexed { i, kind ->
                if (i > 0) FoldLine(Modifier.padding(horizontal = 18.dp))
                Row(Modifier.padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).testTag("account_kind_${kind.name.lowercase()}")
                            .selectable(kind == selected, enabled = enabled, role = Role.RadioButton) { onSelect(kind) }
                            .heightIn(min = 64.dp).padding(start = 18.dp, top = 10.dp, end = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(kind.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(strings.name(kind), style = MaterialTheme.typography.titleMedium)
                            Text(
                                strings.hint(kind),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        RadioButton(kind == selected, onClick = null, enabled = enabled)
                    }
                    ListenButton(spoken(strings.name(kind), strings.hint(kind)), strings.name(kind))
                }
            }
        }
    }
}

class SignUpActions(
    val onUser: (UserForm) -> Unit,
    val onHospital: (HospitalForm) -> Unit,
    val onDriver: (DriverForm) -> Unit,
    /** The hospital or ambulance was sent before, from another phone for example, so there is nothing to fill in. */
    val onAlreadySent: (AccountKind) -> Unit,
    val onSeeAmbulances: () -> Unit,
    val onSignOut: () -> Unit,
    val onToggleLanguage: () -> Unit,
    /** Set when someone who has signed up already came back to change the kind of account. */
    val onBack: (() -> Unit)? = null,
)

/** Shown after the first sign-in, and again to change it: choose the kind of account and fill in its details. */
@Composable
fun SignUpScreen(
    initialKind: AccountKind,
    accountName: String,
    account: Account,
    myHospitals: List<Hospital>,
    myAmbulances: List<Ambulance>,
    busy: Boolean,
    snackbar: SnackbarHostState,
    actions: SignUpActions,
) {
    val strings = LocalAppStrings.current
    val colors = LocalParchaColors.current
    var kind by rememberSaveable { mutableStateOf(initialKind) }
    var checked by rememberSaveable { mutableStateOf(false) }
    var userForm by rememberSaveable { mutableStateOf(UserForm(accountName, account.phone, account.city)) }
    var hospitalForm by rememberSaveable { mutableStateOf(HospitalForm()) }
    var driverForm by rememberSaveable { mutableStateOf(DriverForm(name = accountName)) }
    // The name on the Google account can arrive after the screen does.
    LaunchedEffect(accountName) {
        if (userForm.name.isBlank()) userForm = userForm.copy(name = accountName)
        if (driverForm.name.isBlank()) driverForm = driverForm.copy(name = accountName)
    }
    val sentHospital = myHospitals.firstOrNull().takeIf { kind == AccountKind.HOSPITAL }
    val sentAmbulance = myAmbulances.firstOrNull().takeIf { kind == AccountKind.DRIVER }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            InkTopBar(
                strings.appName,
                navigationIcon = {
                    actions.onBack?.let { back ->
                        IconAction(Icons.AutoMirrored.Rounded.ArrowBack, strings.back, back)
                    }
                },
            ) { LanguageButton(actions.onToggleLanguage) }
        },
    ) { padding ->
        ParchaPage(Modifier.padding(padding).consumeWindowInsets(padding)) {
            item {
                Masthead(strings.signUp.formTitle) {
                    TextButton(
                        onClick = actions.onSignOut,
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.onInkField),
                        modifier = Modifier.testTag("sign_out_button"),
                    ) { Text(strings.signOut) }
                }
            }
            item {
                AccountKindChoice(kind, { kind = it; checked = false }, Modifier.pageWidth().padding(top = 8.dp), enabled = !busy)
            }
            item {
                when {
                    sentHospital != null -> HospitalCard(sentHospital, Modifier.pageWidth())
                    sentAmbulance != null -> AmbulanceCard(sentAmbulance, null, Modifier.pageWidth())
                    kind == AccountKind.USER -> UserFields(userForm, checked) { userForm = it }
                    kind == AccountKind.HOSPITAL -> HospitalFields(hospitalForm, checked) { hospitalForm = it }
                    else -> DriverFields(driverForm, checked) { driverForm = it }
                }
            }
            item {
                ReadableText(
                    if (kind == AccountKind.USER) strings.signUp.userNote else strings.signUp.reviewNote,
                    Modifier.pageWidth(),
                    MaterialTheme.typography.bodyMedium,
                )
            }
            item {
                PrimaryButton(
                    text = if (busy) strings.signUp.finishing else strings.signUp.finish,
                    onClick = {
                        checked = true
                        when {
                            sentHospital != null || sentAmbulance != null -> actions.onAlreadySent(kind)
                            kind == AccountKind.USER -> if (userForm.isComplete) actions.onUser(userForm)
                            kind == AccountKind.HOSPITAL -> if (hospitalForm.isComplete) actions.onHospital(hospitalForm)
                            else -> if (driverForm.isComplete) actions.onDriver(driverForm)
                        }
                    },
                    busy = busy,
                    modifier = Modifier.pageWidth().testTag("finish_sign_up_button"),
                )
            }
            item { Call102Card(Modifier.pageWidth().padding(top = 8.dp), actions.onSeeAmbulances) }
        }
    }
}

@Composable
private fun UserFields(form: UserForm, checked: Boolean, onChange: (UserForm) -> Unit) {
    val strings = LocalAppStrings.current
    fun short(value: String) = strings.fillAtLeast2.takeIf { checked && !value.isFilled() }
    Paper(Modifier.pageWidth()) {
        ParchaField(
            form.name, { onChange(form.copy(name = it)) }, strings.signUp.fullName, Modifier.testTag("user_name_input"),
            error = short(form.name), capitalization = KeyboardCapitalization.Words, maxLength = 120,
        )
        PhoneField(form.phone, strings.phone, required = checked) { onChange(form.copy(phone = it)) }
        ParchaField(
            form.city, { onChange(form.copy(city = it)) }, strings.city,
            error = short(form.city), capitalization = KeyboardCapitalization.Words, maxLength = 80,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DriverFields(form: DriverForm, checked: Boolean, onChange: (DriverForm) -> Unit) {
    val strings = LocalAppStrings.current
    fun short(value: String) = strings.fillAtLeast2.takeIf { checked && !value.isFilled() }
    Paper(Modifier.pageWidth()) {
        ParchaField(
            form.name, { onChange(form.copy(name = it)) }, strings.signUp.driverName, Modifier.testTag("driver_name_input"),
            error = short(form.name), capitalization = KeyboardCapitalization.Words, maxLength = 100,
        )
        PhoneField(form.phone, strings.phone, required = checked) { onChange(form.copy(phone = it)) }
        ParchaField(
            form.licence, { onChange(form.copy(licence = it)) }, strings.licenceNumber,
            error = short(form.licence), capitalization = KeyboardCapitalization.Characters, maxLength = 80,
        )
        ParchaField(
            form.plate, { onChange(form.copy(plate = it)) }, strings.signUp.vehiclePlate,
            error = short(form.plate), capitalization = KeyboardCapitalization.Characters, maxLength = 40,
        )
        ParchaField(
            form.area, { onChange(form.copy(area = it)) }, strings.serviceArea,
            error = short(form.area), capitalization = KeyboardCapitalization.Words, maxLength = 160,
        )
        val types = listOf("BASIC", "ADVANCED", "NEONATAL")
        CardTitle(strings.signUp.ambulanceType, spoken(listOf(strings.signUp.ambulanceType) + types.map(strings.signUp::ambulanceTypeName)))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            types.forEach { type ->
                FilterChip(
                    selected = form.type == type,
                    onClick = { onChange(form.copy(type = type)) },
                    label = { Text(strings.signUp.ambulanceTypeName(type)) },
                )
            }
        }
    }
}

/** The small title of a card, with a button that reads the whole card. */
@Composable
private fun CardTitle(title: String, speech: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        ListenButton(speech, title)
    }
}

/** How the review of a hospital is going. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HospitalCard(hospital: Hospital, modifier: Modifier = Modifier) {
    val strings = LocalAppStrings.current
    Paper(modifier) {
        CardTitle(
            strings.signUp.yourHospital,
            spoken(
                strings.signUp.yourHospital,
                hospital.name,
                strings.statusName(hospital.status),
                strings.signUp.reviewNote.takeIf { hospital.status == "PENDING" },
                hospital.reviewNote.takeIf(String::isNotBlank)?.let(strings.reviewerNote),
            ),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(hospital.name, style = MaterialTheme.typography.titleLarge)
            ReviewStatusTag(hospital.status)
        }
        if (hospital.status == "PENDING") Text(strings.signUp.reviewNote, style = MaterialTheme.typography.bodyMedium)
        if (hospital.reviewNote.isNotBlank()) {
            Text(strings.reviewerNote(hospital.reviewNote), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** A driver's ambulance and, once it is approved, the switch that says whether it can take a call. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AmbulanceCard(
    ambulance: Ambulance,
    reviewStatus: String?,
    modifier: Modifier = Modifier,
    onAvailability: ((String) -> Unit)? = null,
) {
    val strings = LocalAppStrings.current
    val status = reviewStatus ?: if (ambulance.providerVerified) "VERIFIED" else "PENDING"
    val about = listOf(strings.signUp.ambulanceTypeName(ambulance.ambulanceType), ambulance.driverName).joinToString(", ")
    val canAnswer = ambulance.providerVerified && onAvailability != null
    Paper(modifier) {
        CardTitle(
            strings.signUp.yourAmbulance,
            spoken(
                strings.signUp.yourAmbulance,
                ambulance.vehicleReg,
                strings.statusName(status),
                about,
                strings.signUp.reviewNote.takeIf { !ambulance.providerVerified },
                strings.signUp.availabilityQuestion.takeIf { canAnswer },
                strings.signUp.availabilityNote.takeIf { canAnswer },
            ),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(ambulance.vehicleReg, style = DataType.title)
            ReviewStatusTag(status)
        }
        Text(about, style = MaterialTheme.typography.bodyLarge)
        if (!ambulance.providerVerified) {
            Text(strings.signUp.reviewNote, style = MaterialTheme.typography.bodyMedium)
        } else if (onAvailability != null) {
            Text(strings.signUp.availabilityQuestion, style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("AVAILABLE", "BUSY", "OFFLINE").forEach { option ->
                    FilterChip(
                        selected = ambulance.availability == option,
                        onClick = { onAvailability(option) },
                        label = { Text(strings.signUp.availabilityName(option)) },
                        modifier = Modifier.testTag("availability_${option.lowercase()}"),
                    )
                }
            }
            Text(
                strings.signUp.availabilityNote,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** On the account screen: which kind of account this is, with a way to choose again. */
@Composable
fun AccountKindCard(account: Account, onChange: () -> Unit, modifier: Modifier = Modifier) {
    val strings = LocalAppStrings.current
    val kind = account.kind ?: return
    val title = strings.signUp.accountKind(strings.signUp.name(kind))
    val details = listOf(strings.phone to account.phone, strings.city to account.city)
        .filter { it.second.isNotBlank() }.map { (label, value) -> "$label: $value" }
    Paper(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            ListenButton(spoken(listOf(title) + details), title)
        }
        details.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
        SecondaryButton(strings.signUp.change, onChange, Modifier.testTag("change_account_kind"))
    }
}
