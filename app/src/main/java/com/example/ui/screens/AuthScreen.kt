package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.auth.attemptAutoSignIn
import com.example.auth.onGoogleSignInClicked
import com.example.core.AccountKind
import com.example.core.LocalAppStrings
import com.example.core.UserMessage
import com.example.core.spoken
import com.example.ui.components.Call102Card
import com.example.ui.components.Entrance
import com.example.ui.components.LanguageButton
import com.example.ui.components.ListenButton
import com.example.ui.components.Notice
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReadableText
import com.example.ui.components.SlipIllustration
import com.example.ui.components.marigoldButtonColors
import com.example.ui.components.pageWidth
import com.example.ui.theme.LocalParchaColors

@Composable
fun AuthScreen(
    kind: AccountKind,
    onKind: (AccountKind) -> Unit,
    onToggleLanguage: () -> Unit,
    onSeeAmbulances: () -> Unit,
    onAuthSuccess: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    var triedAutoSignIn by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<UserMessage?>(null) }

    LaunchedEffect(Unit) {
        if (!triedAutoSignIn) {
            triedAutoSignIn = true
            busy = true
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = onAuthSuccess,
                onUnauthenticated = { busy = false },
                scope = scope,
            )
        }
    }

    AuthContent(
        busy = busy,
        error = error,
        kind = kind,
        onKind = onKind,
        onToggleLanguage = onToggleLanguage,
        onSeeAmbulances = onSeeAmbulances,
        onSignIn = {
            busy = true
            error = null
            onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = onAuthSuccess,
                onAuthError = { busy = false; error = it },
                scope = scope,
                onAuthCancelled = { busy = false },
            )
        },
    )
}

@Composable
fun AuthContent(
    busy: Boolean,
    error: UserMessage?,
    kind: AccountKind,
    onKind: (AccountKind) -> Unit,
    onToggleLanguage: () -> Unit,
    onSeeAmbulances: () -> Unit,
    onSignIn: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val colors = LocalParchaColors.current
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        InkTopBar(strings.appName) { LanguageButton(onToggleLanguage) }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Surface(color = colors.inkField, contentColor = colors.onInkField, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.pageWidth().padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Entrance(0) { SlipIllustration(Modifier.fillMaxWidth().height(210.dp)) }
                    Entrance(1) {
                        Text(
                            strings.authHeadline,
                            style = MaterialTheme.typography.displayMedium,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                    Entrance(2) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                strings.authBody, Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge, color = colors.onInkFieldMuted,
                            )
                            ListenButton(spoken(strings.authHeadline, strings.authBody), strings.authHeadline)
                        }
                    }
                    AccountKindChoice(kind, onKind, enabled = !busy)
                    if (error != null) Notice(error(strings), colors.danger, title = strings.signInTitle)
                    PrimaryButton(
                        text = if (busy) strings.signingIn else strings.signIn,
                        onClick = onSignIn,
                        busy = busy,
                        colors = marigoldButtonColors(),
                        modifier = Modifier.fillMaxWidth().testTag("google_sign_in_button"),
                    )
                    ReadableText(strings.authWhy, style = MaterialTheme.typography.bodySmall, color = colors.onInkFieldMuted)
                }
            }
            Call102Card(Modifier.pageWidth().padding(bottom = 24.dp), onSeeAmbulances)
        }
    }
}
