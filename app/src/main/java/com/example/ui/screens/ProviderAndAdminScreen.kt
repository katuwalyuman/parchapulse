package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.Account
import com.example.core.AccountKind
import com.example.core.AppStrings
import com.example.core.LocalAppStrings
import com.example.core.UiState
import com.example.core.spoken
import com.example.data.AmbulanceProvider
import com.example.data.Hospital
import com.example.data.VerificationStatus
import com.example.ui.components.EmptyState
import com.example.ui.components.ListenButton
import com.example.ui.components.Masthead
import com.example.ui.components.Notice
import com.example.ui.components.Paper
import com.example.ui.components.ParchaField
import com.example.ui.components.ParchaPage
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReviewStatusTag
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SectionTitle
import com.example.ui.components.pageWidth
import com.example.ui.components.stateItems
import com.example.ui.theme.DataType
import com.example.ui.theme.LocalParchaColors
import com.example.viewmodel.AmbulanceForm
import com.example.viewmodel.HospitalForm
import com.example.viewmodel.isFilled
import com.example.viewmodel.isPhone

private enum class AccountTab(val label: (AppStrings) -> String) {
    HOSPITAL({ it.tabHospitalForm }),
    AMBULANCE({ it.tabAmbulanceForm }),
    REVIEW({ it.tabReview }),
    DEMO({ it.tabDemo }),
}

/** What a reviewer and an applicant both need to see, for either kind of application. */
private class Application(
    val id: String,
    val name: String,
    val licence: String,
    val place: String,
    val phone: String,
    val document: String,
    val status: String,
    val note: String,
    /** Patients are given this number first, so a reviewer has to see it too. */
    val emergencyPhone: String = "",
)

private fun Hospital.toApplication() =
    Application(id, name, licenseNumber, "$address, $city", phone, docReference, status, reviewNote, emergencyPhone)

private fun AmbulanceProvider.toApplication() =
    Application(id, serviceName, licenseNumber, serviceArea, contactPhone, docReference, status, reviewNote)

@Composable
fun ProviderAndAdminScreen(
    account: Account,
    onChangeAccount: () -> Unit,
    accountName: String,
    isAdmin: Boolean,
    isSubmitting: Boolean,
    reviewingIds: Set<String>,
    myHospitals: UiState<List<Hospital>>,
    myProviders: UiState<List<AmbulanceProvider>>,
    adminHospitals: UiState<List<Hospital>>,
    adminProviders: UiState<List<AmbulanceProvider>>,
    demoHospitals: List<Hospital>,
    demoProviders: List<AmbulanceProvider>,
    onSubmitHospital: (HospitalForm, onSent: () -> Unit) -> Unit,
    onSubmitAmbulance: (AmbulanceForm, onSent: () -> Unit) -> Unit,
    onReviewHospital: (Hospital, VerificationStatus) -> Unit,
    onReviewProvider: (AmbulanceProvider, VerificationStatus) -> Unit,
    onReviewDemoHospital: (String, VerificationStatus) -> Unit,
    onReviewDemoProvider: (String, VerificationStatus) -> Unit,
    onRetry: () -> Unit,
    onSignOut: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val colors = LocalParchaColors.current
    var tab by rememberSaveable { mutableStateOf(if (account.kind == AccountKind.DRIVER) AccountTab.AMBULANCE else AccountTab.HOSPITAL) }
    // Held here, above the tabs, so a half-filled form is still there after looking at another tab.
    var hospitalForm by rememberSaveable { mutableStateOf(HospitalForm()) }
    var hospitalChecked by rememberSaveable { mutableStateOf(false) }
    var ambulanceForm by rememberSaveable { mutableStateOf(AmbulanceForm()) }
    var ambulanceChecked by rememberSaveable { mutableStateOf(false) }

    ParchaPage {
        item {
            Masthead(accountName.ifBlank { strings.accountTitle }) {
                TextButton(
                    onClick = onSignOut,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.onInkField),
                    contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
                    modifier = Modifier.testTag("sign_out_button"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                    Text("  ${strings.signOut}")
                }
            }
        }
        item { AccountKindCard(account, onChangeAccount, Modifier.pageWidth().padding(top = 8.dp)) }
        item {
            PrimaryScrollableTabRow(
                selectedTabIndex = tab.ordinal,
                containerColor = MaterialTheme.colorScheme.background,
                edgePadding = 4.dp,
                modifier = Modifier.fillMaxWidth().wrapContentWidth().widthIn(max = 760.dp),
            ) {
                AccountTab.entries.forEach { item ->
                    Tab(
                        selected = item == tab,
                        onClick = { tab = item },
                        text = { Text(item.label(strings)) },
                        modifier = Modifier.testTag("account_tab_${item.name.lowercase()}"),
                    )
                }
            }
        }
        when (tab) {
            AccountTab.HOSPITAL -> {
                item { SectionTitle(strings.registerHospital, Modifier.pageWidth(), strings.registerNote) }
                item { HospitalFields(hospitalForm, hospitalChecked) { hospitalForm = it } }
                item {
                    SendButton(isSubmitting, "submit_hospital_button") {
                        hospitalChecked = true
                        if (hospitalForm.isComplete) {
                            onSubmitHospital(hospitalForm) {
                                hospitalForm = HospitalForm()
                                hospitalChecked = false
                            }
                        }
                    }
                }
                myApplications(myHospitals, onRetry, Hospital::toApplication)
            }
            AccountTab.AMBULANCE -> {
                item { SectionTitle(strings.registerAmbulance, Modifier.pageWidth(), strings.registerNote) }
                item { AmbulanceFields(ambulanceForm, ambulanceChecked) { ambulanceForm = it } }
                item {
                    SendButton(isSubmitting, "submit_ambulance_provider_button") {
                        ambulanceChecked = true
                        if (ambulanceForm.isComplete) {
                            onSubmitAmbulance(ambulanceForm) {
                                ambulanceForm = AmbulanceForm()
                                ambulanceChecked = false
                            }
                        }
                    }
                }
                myApplications(myProviders, onRetry, AmbulanceProvider::toApplication)
            }
            AccountTab.REVIEW -> if (isAdmin) {
                reviewQueue({ it.hospitalQueue }, adminHospitals, reviewingIds, onRetry, Hospital::toApplication, onReviewHospital)
                reviewQueue({ it.ambulanceQueue }, adminProviders, reviewingIds, onRetry, AmbulanceProvider::toApplication, onReviewProvider)
            } else {
                item { EmptyState(strings.reviewersOnly, Modifier.pageWidth()) }
            }
            AccountTab.DEMO -> {
                item { Notice(strings.demoReviewNote, colors.marigold, Modifier.pageWidth()) }
                reviewQueue(
                    { it.hospitalQueue }, UiState.Success(demoHospitals), emptySet(), onRetry, Hospital::toApplication,
                ) { item, status -> onReviewDemoHospital(item.id, status) }
                reviewQueue(
                    { it.ambulanceQueue }, UiState.Success(demoProviders), emptySet(), onRetry, AmbulanceProvider::toApplication,
                ) { item, status -> onReviewDemoProvider(item.id, status) }
            }
        }
    }
}

private fun <T> LazyListScope.myApplications(state: UiState<List<T>>, onRetry: () -> Unit, view: (T) -> Application) {
    item { SectionTitle(LocalAppStrings.current.yourApplications, Modifier.pageWidth()) }
    stateItems(
        state = state,
        key = { view(it).id },
        failedTitle = { it.applicationsFailed },
        onRetry = onRetry,
        empty = { EmptyState(LocalAppStrings.current.noApplications) },
    ) { ApplicationSlip(view(it)) }
}

private fun <T> LazyListScope.reviewQueue(
    title: (AppStrings) -> String,
    state: UiState<List<T>>,
    reviewingIds: Set<String>,
    onRetry: () -> Unit,
    view: (T) -> Application,
    onReview: (T, VerificationStatus) -> Unit,
) {
    item { SectionTitle(title(LocalAppStrings.current), Modifier.pageWidth()) }
    stateItems(
        state = state,
        key = { view(it).id },
        failedTitle = { it.applicationsFailed },
        onRetry = onRetry,
        empty = { EmptyState(LocalAppStrings.current.nothingToReview) },
    ) { item ->
        val application = view(item)
        ApplicationSlip(application, canReview = application.id !in reviewingIds) { onReview(item, it) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApplicationSlip(
    application: Application,
    canReview: Boolean = false,
    onReview: ((VerificationStatus) -> Unit)? = null,
) {
    val strings = LocalAppStrings.current
    val licence = strings.licence(application.licence)
    val document = application.document.takeIf(String::isNotBlank)?.let { "${strings.documentReference}: $it" }
    val emergency = application.emergencyPhone.takeIf(String::isNotBlank)?.let { "${strings.emergencyPhone}: $it" }
    val note = application.note.takeIf(String::isNotBlank)?.let(strings.reviewerNote)
    Paper {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(application.name, style = MaterialTheme.typography.titleLarge)
                ReviewStatusTag(application.status)
            }
            ListenButton(
                spoken(
                    application.name, strings.statusName(application.status), licence, application.place, application.phone, emergency, document, note,
                ),
                application.name,
            )
        }
        Text(licence, style = MaterialTheme.typography.bodyMedium)
        Text(application.place, style = MaterialTheme.typography.bodyMedium)
        Text(application.phone, style = DataType.body)
        if (emergency != null) Text(emergency, style = MaterialTheme.typography.bodyMedium)
        if (document != null) Text(document, style = MaterialTheme.typography.bodyMedium)
        if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium)
        if (onReview != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    strings.approve,
                    { onReview(VerificationStatus.VERIFIED) },
                    Modifier.testTag("approve_${application.id}"),
                    enabled = canReview && application.status != VerificationStatus.VERIFIED.name,
                )
                SecondaryButton(
                    strings.decline,
                    { onReview(VerificationStatus.REJECTED) },
                    Modifier.testTag("decline_${application.id}"),
                    enabled = canReview && application.status != VerificationStatus.REJECTED.name,
                )
            }
        }
    }
}

@Composable
private fun SendButton(busy: Boolean, tag: String, onClick: () -> Unit) {
    val strings = LocalAppStrings.current
    PrimaryButton(
        text = if (busy) strings.sendingForReview else strings.sendForReview,
        onClick = onClick,
        busy = busy,
        modifier = Modifier.pageWidth().testTag(tag),
    )
}

@Composable
internal fun HospitalFields(form: HospitalForm, checked: Boolean, onChange: (HospitalForm) -> Unit) {
    val strings = LocalAppStrings.current
    val words = KeyboardCapitalization.Words
    fun short(value: String) = strings.fillAtLeast2.takeIf { checked && !value.isFilled() }
    Paper(Modifier.pageWidth()) {
        ParchaField(
            form.name, { onChange(form.copy(name = it)) }, strings.hospitalName,
            Modifier.testTag("hospital_name_input"), error = short(form.name), capitalization = words, maxLength = 160,
        )
        ParchaField(
            form.licence, { onChange(form.copy(licence = it)) }, strings.licenceNumber,
            error = short(form.licence), capitalization = KeyboardCapitalization.Characters, maxLength = 80,
        )
        ParchaField(
            form.city, { onChange(form.copy(city = it)) }, strings.city, error = short(form.city), capitalization = words, maxLength = 80,
        )
        ParchaField(
            form.address, { onChange(form.copy(address = it)) }, strings.address,
            error = short(form.address), capitalization = words, maxLength = 240,
        )
        PhoneField(form.phone, strings.phone, required = checked) { onChange(form.copy(phone = it)) }
        PhoneField(form.emergencyPhone, strings.emergencyPhone, required = false) { onChange(form.copy(emergencyPhone = it)) }
        ParchaField(
            form.departments, { onChange(form.copy(departments = it)) }, strings.departments,
            placeholder = strings.departmentsHint, capitalization = words,
        )
        ParchaField(
            form.hours, { onChange(form.copy(hours = it)) }, strings.openingHours, placeholder = strings.hoursHint, maxLength = 120,
        )
        ParchaField(form.about, { onChange(form.copy(about = it)) }, strings.about, minLines = 3, maxLength = 800)
        ParchaField(form.document, { onChange(form.copy(document = it)) }, strings.documentReference, maxLength = 200)
    }
}

@Composable
private fun AmbulanceFields(form: AmbulanceForm, checked: Boolean, onChange: (AmbulanceForm) -> Unit) {
    val strings = LocalAppStrings.current
    val words = KeyboardCapitalization.Words
    fun short(value: String) = strings.fillAtLeast2.takeIf { checked && !value.isFilled() }
    Paper(Modifier.pageWidth()) {
        ParchaField(
            form.name, { onChange(form.copy(name = it)) }, strings.serviceName,
            error = short(form.name), capitalization = words, maxLength = 160,
        )
        ParchaField(
            form.licence, { onChange(form.copy(licence = it)) }, strings.licenceNumber,
            error = short(form.licence), capitalization = KeyboardCapitalization.Characters, maxLength = 80,
        )
        PhoneField(form.phone, strings.phone, required = checked) { onChange(form.copy(phone = it)) }
        ParchaField(
            form.area, { onChange(form.copy(area = it)) }, strings.serviceArea,
            error = short(form.area), capitalization = words, maxLength = 160,
        )
        ParchaField(
            form.vehicles, { onChange(form.copy(vehicles = it.filter(Char::isDigit))) }, strings.vehicleCount,
            keyboardType = KeyboardType.Number, maxLength = 3,
        )
        ParchaField(form.document, { onChange(form.copy(document = it)) }, strings.documentReference, maxLength = 200)
    }
}

@Composable
internal fun PhoneField(value: String, label: String, required: Boolean, onChange: (String) -> Unit) {
    ParchaField(
        value, onChange, label,
        error = LocalAppStrings.current.fillPhone.takeIf { required && !value.isPhone() },
        keyboardType = KeyboardType.Phone,
        maxLength = 40,
    )
}
