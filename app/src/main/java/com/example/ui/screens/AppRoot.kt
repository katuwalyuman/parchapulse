package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOutUser
import com.example.core.Account
import com.example.core.AccountKind
import com.example.core.AccountPreferences
import com.example.core.AppLanguage
import com.example.core.AppStrings
import com.example.core.EnglishStrings
import com.example.core.LocalAppLanguage
import com.example.core.LocalAppStrings
import com.example.core.LocalVoice
import com.example.core.LocalePreferences
import com.example.core.NepaliStrings
import com.example.core.TtsHelper
import com.example.core.UiState
import com.example.core.items
import com.example.data.LocalPrescriptionScanner
import com.example.data.ParchaPulseRepository
import com.example.ui.components.IconAction
import com.example.ui.components.LanguageButton
import com.example.ui.components.SmallPrint
import com.example.ui.components.pageWidth
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LocalParchaColors
import com.example.ui.theme.ParchaPulseTheme
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.PracticeViewModel
import com.example.viewmodel.ScannerViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class AppTab(val icon: ImageVector, val label: (AppStrings) -> String) {
    HOME(Icons.Rounded.Home, { it.tabHome }),
    SCAN(Icons.Rounded.DocumentScanner, { it.tabScan }),
    HOSPITALS(Icons.Rounded.LocalHospital, { it.tabHospitals }),
    MEDICINES(Icons.Rounded.Medication, { it.tabMedicines }),
    ACCOUNT(Icons.Rounded.AccountCircle, { it.tabAccount }),
}

@Composable
fun ParchaPulseAppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localePrefs = remember { LocalePreferences(context.applicationContext) }
    val language by localePrefs.languageFlow.collectAsStateWithLifecycle(initialValue = AppLanguage.ENGLISH)
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var showAmbulances by rememberSaveable { mutableStateOf(false) }
    var chosenKind by rememberSaveable { mutableStateOf(AccountKind.USER) }
    val practice: PracticeViewModel = viewModel()

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val strings = if (language == AppLanguage.NEPALI) NepaliStrings else EnglishStrings
    val currentStrings by rememberUpdatedState(strings)
    val voice = remember { TtsHelper(context) { Toast.makeText(context, it(currentStrings), Toast.LENGTH_LONG).show() } }
    DisposableEffect(Unit) { onDispose(voice::shutdown) }
    DisposableEffect(language) {
        voice.language = language
        onDispose(voice::stop)
    }
    DisposableEffect(showAmbulances, currentUser?.uid) { onDispose(voice::stop) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { voice.stop() }

    val toggleLanguage: () -> Unit = {
        val next = if (language == AppLanguage.ENGLISH) AppLanguage.NEPALI else AppLanguage.ENGLISH
        scope.launch { localePrefs.setLanguage(next) }
    }

    ParchaPulseTheme(isNepali = language == AppLanguage.NEPALI) {
        CompositionLocalProvider(
            LocalAppLanguage provides language,
            LocalAppStrings provides strings,
            LocalVoice provides voice,
        ) {
            val uid = currentUser?.uid
            when {
                uid != null -> key(uid) {
                    SignedInApp(
                        uid = uid,
                        chosenKind = chosenKind,
                        practice = practice,
                        showAmbulances = showAmbulances,
                        onShowAmbulances = { showAmbulances = it },
                        onToggleLanguage = toggleLanguage,
                    )
                }
                showAmbulances -> EmergencyScreen(
                    ambulances = null,
                    practice = practice,
                    onBack = { showAmbulances = false },
                    onRetry = {},
                    onToggleLanguage = toggleLanguage,
                )
                else -> AuthScreen(
                    kind = chosenKind,
                    onKind = { chosenKind = it },
                    onToggleLanguage = toggleLanguage,
                    onSeeAmbulances = { showAmbulances = true },
                    onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                )
            }
        }
    }
}

/** The ink bar at the top of every screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InkTopBar(
    title: String,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit,
) {
    val colors = LocalParchaColors.current
    TopAppBar(
        title = {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        navigationIcon = navigationIcon,
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = colors.inkField,
            titleContentColor = colors.onInkField,
            navigationIconContentColor = colors.onInkField,
            actionIconContentColor = colors.onInkField,
        ),
    )
}

@Composable
private fun SignedInApp(
    uid: String,
    chosenKind: AccountKind,
    practice: PracticeViewModel,
    showAmbulances: Boolean,
    onShowAmbulances: (Boolean) -> Unit,
    onToggleLanguage: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val language = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val snackbar = remember { SnackbarHostState() }

    val mainVm: MainViewModel = viewModel(
        key = "main_$uid",
        factory = viewModelFactory {
            initializer { MainViewModel(ParchaPulseRepository(context.applicationContext), uid, language.code) }
        },
    )
    val scannerVm: ScannerViewModel = viewModel(
        key = "scan_$uid",
        factory = viewModelFactory {
            initializer {
                ScannerViewModel(
                    ParchaPulseRepository(context.applicationContext),
                    LocalPrescriptionScanner(),
                    uid,
                    createSavedStateHandle(),
                )
            }
        },
    )

    val profile by mainVm.userProfile.collectAsStateWithLifecycle()
    val isAdmin by mainVm.isAdmin.collectAsStateWithLifecycle()
    val prescriptions by mainVm.prescriptions.collectAsStateWithLifecycle()
    val schedules by mainVm.schedules.collectAsStateWithLifecycle()
    val duplicates by mainVm.duplicateWarnings.collectAsStateWithLifecycle()
    val notifications by mainVm.notifications.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableStateOf(AppTab.HOME) }
    var showUpdates by rememberSaveable { mutableStateOf(false) }
    var changingAccount by rememberSaveable { mutableStateOf(false) }

    // The stop button goes away with its screen, so the voice stops too.
    val voice = LocalVoice.current
    DisposableEffect(tab, changingAccount) { onDispose(voice::stop) }

    val currentStrings by rememberUpdatedState(strings)
    LaunchedEffect(mainVm) {
        mainVm.messages.collect { snackbar.showSnackbar(it(currentStrings)) }
    }
    // The profile must exist first, or a new account would write to a missing document.
    LaunchedEffect(language, profile) {
        if (profile is UiState.Success) mainVm.syncLanguageToProfile(language.code)
    }

    val screens = rememberSaveableStateHolder()
    if (showAmbulances) {
        val ambulances by mainVm.ambulances.collectAsStateWithLifecycle()
        screens.SaveableStateProvider("ambulances") {
            EmergencyScreen(
                ambulances = ambulances,
                practice = practice,
                onBack = { onShowAmbulances(false) },
                onRetry = mainVm::retryLists,
                onToggleLanguage = onToggleLanguage,
            )
        }
        return
    }

    val accounts = remember { AccountPreferences(context.applicationContext) }
    // Null only while it is being read from the phone, which takes a moment.
    val account by remember(uid) { accounts.account(uid) }.collectAsStateWithLifecycle(initialValue = null)
    val saveAccount: (Account) -> Unit = {
        changingAccount = false
        scope.launch { accounts.save(uid, it) }
    }
    val known = account
    val name = (profile as? UiState.Success)?.data?.displayName.orEmpty()
    if (known?.kind == null || changingAccount) {
        if (known == null) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
            return
        }
        val isSubmitting by mainVm.isSubmitting.collectAsStateWithLifecycle()
        val myHospitals by mainVm.myHospitals.collectAsStateWithLifecycle()
        val myAmbulances by mainVm.myAmbulances.collectAsStateWithLifecycle()
        val stopChanging = { changingAccount = false }
        BackHandler(enabled = known.kind != null, onBack = stopChanging)
        SignUpScreen(
            initialKind = known.kind ?: chosenKind,
            accountName = name,
            account = known,
            myHospitals = myHospitals.items,
            myAmbulances = myAmbulances.items,
            busy = isSubmitting,
            snackbar = snackbar,
            actions = SignUpActions(
                onUser = { form ->
                    mainVm.signUpUser(form)
                    saveAccount(Account(AccountKind.USER, form.phone, form.city))
                },
                onHospital = { form -> mainVm.submitHospital(form, strings) { saveAccount(known.copy(kind = AccountKind.HOSPITAL)) } },
                onDriver = { form -> mainVm.signUpDriver(form, strings) { saveAccount(known.copy(kind = AccountKind.DRIVER)) } },
                onAlreadySent = { saveAccount(known.copy(kind = it)) },
                onSeeAmbulances = { onShowAmbulances(true) },
                onSignOut = { signOutUser(credentialManager, scope) },
                onToggleLanguage = onToggleLanguage,
                onBack = stopChanging.takeIf { known.kind != null },
            ),
        )
        return
    }

    val myAmbulance = if (known.kind == AccountKind.DRIVER) {
        val mine by mainVm.myAmbulances.collectAsStateWithLifecycle()
        mine.items.firstOrNull()
    } else {
        null
    }
    if (myAmbulance != null && myAmbulance.providerVerified && myAmbulance.availability == "AVAILABLE") {
        StillFreeEffect(myAmbulance.id, mainVm)
    }

    BackHandler(enabled = tab != AppTab.HOME) { tab = AppTab.HOME }

    val pdfTarget = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { target ->
        if (target != null) mainVm.saveMedicineFile(context, target, strings, language)
    }
    AppFrame(
        tab = tab,
        onTab = { tab = it },
        snackbar = snackbar,
        unread = notifications.items.count { !it.readStatus },
        onToggleLanguage = onToggleLanguage,
        onShowUpdates = { showUpdates = true },
    ) { shown ->
        screens.SaveableStateProvider(shown.name) {
            when (shown) {
                AppTab.HOME -> PatientDashboardScreen(
                    profile = profile,
                    prescriptions = prescriptions,
                    schedules = schedules,
                    duplicates = duplicates,
                    onRetryProfile = { mainVm.loadProfile(language.code) },
                    onRetryLists = mainVm::retryLists,
                    onOpen = { tab = it },
                    onSeeAmbulances = { onShowAmbulances(true) },
                    accountCard = when (known.kind) {
                        AccountKind.USER -> null
                        AccountKind.HOSPITAL -> {
                            val mine by mainVm.myHospitals.collectAsStateWithLifecycle()
                            mine.items.firstOrNull()?.let { hospital -> { HospitalCard(hospital, Modifier.pageWidth()) } }
                        }
                        AccountKind.DRIVER -> myAmbulance?.let { unit ->
                            {
                                val providers by mainVm.myProviders.collectAsStateWithLifecycle()
                                AmbulanceCard(
                                    unit,
                                    providers.items.firstOrNull { it.id == unit.providerId }?.status,
                                    Modifier.pageWidth(),
                                ) { mainVm.setAvailability(unit, it) }
                            }
                        }
                    },
                )
                AppTab.SCAN -> PrescriptionScannerScreen(
                    viewModel = scannerVm,
                    saved = prescriptions.items,
                    onSaved = { message ->
                        mainVm.showMessage(message)
                        tab = AppTab.MEDICINES
                    },
                    onMessage = mainVm::showMessage,
                )
                AppTab.HOSPITALS -> {
                    val hospitals by mainVm.verifiedHospitals.collectAsStateWithLifecycle()
                    HospitalDirectoryScreen(hospitals, practice.hospitals, mainVm::retryLists)
                }
                AppTab.MEDICINES -> PrescriptionsVaultScreen(
                    prescriptions = prescriptions,
                    schedules = schedules,
                    duplicates = duplicates,
                    onScan = { tab = AppTab.SCAN },
                    onDeletePrescription = { mainVm.deletePrescription(context, it) },
                    onAddSchedule = mainVm::addSchedule,
                    onDeleteSchedule = mainVm::deleteSchedule,
                    onRetry = mainVm::retryLists,
                    packActions = PackActions(
                        onAdd = { slip, index ->
                            scannerVm.startPackFor(slip.id, index, prescriptions.items)
                            tab = AppTab.SCAN
                        },
                        onRemove = { slip, index -> mainVm.removePack(context, slip, index) },
                        onMoveToSlip = mainVm::movePackToSlip,
                        onSavePdf = { pdfTarget.launch("ParchaPulse-medicines.pdf") },
                    ),
                )
                AppTab.ACCOUNT -> {
                    val isSubmitting by mainVm.isSubmitting.collectAsStateWithLifecycle()
                    val reviewingIds by mainVm.reviewingIds.collectAsStateWithLifecycle()
                    val myHospitals by mainVm.myHospitals.collectAsStateWithLifecycle()
                    val myProviders by mainVm.myProviders.collectAsStateWithLifecycle()
                    val adminHospitals by mainVm.adminHospitals.collectAsStateWithLifecycle()
                    val adminProviders by mainVm.adminProviders.collectAsStateWithLifecycle()
                    val demoHospitals by practice.pendingHospitals.collectAsStateWithLifecycle()
                    val demoProviders by practice.pendingProviders.collectAsStateWithLifecycle()
                    ProviderAndAdminScreen(
                        account = known,
                        onChangeAccount = { changingAccount = true },
                        accountName = name,
                        isAdmin = isAdmin,
                        isSubmitting = isSubmitting,
                        reviewingIds = reviewingIds,
                        myHospitals = myHospitals,
                        myProviders = myProviders,
                        adminHospitals = adminHospitals,
                        adminProviders = adminProviders,
                        demoHospitals = demoHospitals,
                        demoProviders = demoProviders,
                        onSubmitHospital = { form, onSent -> mainVm.submitHospital(form, strings, onSent) },
                        onSubmitAmbulance = { form, onSent -> mainVm.submitAmbulance(form, strings, onSent) },
                        onReviewHospital = { item, status -> mainVm.reviewHospital(item, status, strings) },
                        onReviewProvider = { item, status -> mainVm.reviewProvider(item, status, strings) },
                        onReviewDemoHospital = practice::reviewHospital,
                        onReviewDemoProvider = practice::reviewProvider,
                        onRetry = mainVm::retryLists,
                        onSignOut = { signOutUser(credentialManager, scope) },
                    )
                }
            }
        }
    }

    if (showUpdates) {
        UpdatesSheet(
            notifications = notifications,
            onRetry = mainVm::retryLists,
            onMarkRead = mainVm::markNotificationRead,
            onDismiss = { showUpdates = false },
        )
    }
}

/** Patients only see units that reported in the last five minutes, so a free driver's phone reports while the app is open. */
@Composable
private fun StillFreeEffect(ambulanceId: String, viewModel: MainViewModel) {
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(ambulanceId, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.confirmStillFree(ambulanceId)
                delay(4 * 60_000L)
            }
        }
    }
}

@Composable
private fun TabLabel(text: String) = SmallPrint {
    Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** App bar plus tabs: along the bottom on phones, down the side from 600 dp. */
@Composable
fun AppFrame(
    tab: AppTab,
    onTab: (AppTab) -> Unit,
    snackbar: SnackbarHostState,
    unread: Int,
    onToggleLanguage: () -> Unit,
    onShowUpdates: () -> Unit,
    screen: @Composable (AppTab) -> Unit,
) {
    val strings = LocalAppStrings.current
    val fade = if (rememberReducedMotion()) 0 else 220
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                InkTopBar(strings.appName) {
                    LanguageButton(onToggleLanguage)
                    IconAction(
                        Icons.Rounded.Notifications,
                        if (unread > 0) strings.updatesUnread(unread) else strings.updatesTitle,
                        onShowUpdates,
                        Modifier.testTag("updates_button"),
                        count = if (unread > 99) "99+" else "$unread".takeIf { unread > 0 },
                    )
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        AppTab.entries.forEach { item ->
                            NavigationBarItem(
                                selected = item == tab,
                                onClick = { onTab(item) },
                                icon = { Icon(item.icon, contentDescription = null) },
                                label = { TabLabel(item.label(strings)) },
                                colors = NavigationBarItemDefaults.colors(selectedTextColor = MaterialTheme.colorScheme.onSurface),
                                modifier = Modifier.testTag("tab_${item.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Row(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Start),
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        AppTab.entries.forEach { item ->
                            NavigationRailItem(
                                selected = item == tab,
                                onClick = { onTab(item) },
                                icon = { Icon(item.icon, contentDescription = null) },
                                label = { TabLabel(item.label(strings)) },
                                colors = NavigationRailItemDefaults.colors(selectedTextColor = MaterialTheme.colorScheme.onSurface),
                                modifier = Modifier.testTag("tab_${item.name.lowercase()}"),
                            )
                        }
                    }
                }
                Crossfade(tab, Modifier.weight(1f), animationSpec = tween(fade), label = "tab") { screen(it) }
            }
        }
    }
}
