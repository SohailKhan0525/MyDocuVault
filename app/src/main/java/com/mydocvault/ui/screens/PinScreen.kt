package com.mydocvault.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.mydocvault.ui.navigation.NavRoutes
import com.mydocvault.ui.theme.vaultWash
import com.mydocvault.utils.AndroidKeystoreCipher
import com.mydocvault.utils.BiometricAuth
import com.mydocvault.viewmodel.AuthViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class PinStep(val title: String, val hint: String, val action: String) {
    Unlock("Unlock your vault", "Enter your four-digit PIN.", "Unlock"),
    Verify("Enter current PIN", "Verify your identity to change your PIN.", "Continue"),
    Choose("Choose your PIN", "Enter four digits to protect your files.", "Continue"),
    Confirm("Confirm your PIN", "Enter the same four digits again.", "Set PIN")
}

@Composable
fun PinScreen(
    navController: NavController,
    mode: String,
    viewModel: AuthViewModel = hiltViewModel(),
    initialDocumentId: Long? = null
) {
    val biometricEnabled by viewModel.biometricEnabled.collectAsState()
    val savedPin by viewModel.pinState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val changing = mode == "change"
    // Keep entered digits and the verification step out of saved state.
    var pin by remember(mode) { mutableStateOf("") }
    var firstPin by remember(mode) { mutableStateOf("") }
    var verified by remember(mode) { mutableStateOf(false) }
    var error by remember(mode) { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var prompted by remember { mutableStateOf(false) }

    val credentialExists = !savedPin.isNullOrBlank()
    val step = when {
        changing && !verified -> PinStep.Verify
        !changing && (mode != "create" || (credentialExists && !saving)) -> PinStep.Unlock
        firstPin.isEmpty() -> PinStep.Choose
        else -> PinStep.Confirm
    }
    val requiresCredential = step == PinStep.Unlock || step == PinStep.Verify
    val keyUnavailable = requiresCredential && savedPin == AndroidKeystoreCipher.KEY_UNAVAILABLE_SENTINEL
    val canEnter = !saving && (!requiresCredential || (credentialExists && !keyUnavailable))
    val showBiometric = (step == PinStep.Unlock || keyUnavailable) && credentialExists &&
        biometricEnabled && context is FragmentActivity

    fun enterVault() {
        if (navController.currentDestination?.route != NavRoutes.PinPattern) return
        val destination = if (initialDocumentId != null) "${NavRoutes.Document}/$initialDocumentId" else NavRoutes.Home
        navController.navigate(destination) { popUpTo(NavRoutes.PinPattern) { inclusive = true } }
    }

    fun authenticated() {
        if (changing) {
            verified = true
            pin = ""
            error = ""
        } else enterVault()
    }

    fun promptBiometric(manual: Boolean) {
        if (!showBiometric || context !is FragmentActivity) return
        val biometric = BiometricAuth(context)
        if (biometric.canAuthenticate()) {
            biometric.authenticate(
                title = if (changing) "Change your PIN" else "Unlock MyDocuVault",
                subtitle = "Verify your identity",
                onSuccess = { authenticated() },
                onError = { error = it }
            )
        } else if (manual) {
            error = "Biometric unlock is unavailable."
        }
    }
    LaunchedEffect(showBiometric, step) {
        if (step == PinStep.Unlock && showBiometric && !prompted) {
            prompted = true
            promptBiometric(manual = false)
        }
    }

    fun submit() {
        if (pin.length != 4 || !canEnter || saving) return
        when (step) {
            PinStep.Verify, PinStep.Unlock -> {
                if (viewModel.verifyPin(pin)) authenticated()
                else {
                    pin = ""
                    error = "Incorrect PIN. Try again."
                }
            }
            PinStep.Choose -> {
                firstPin = pin
                pin = ""
            }
            PinStep.Confirm -> {
                if (firstPin != pin) {
                    firstPin = ""
                    pin = ""
                    error = "The PINs differed. Choose your PIN again."
                    return
                }
                saving = true
                val confirmed = pin
                scope.launch {
                    try {
                        viewModel.setPin(confirmed)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        saving = false
                        error = "Couldn’t save your PIN. Please try again."
                        return@launch
                    }
                    if (changing) navController.popBackStack() else enterVault()
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().vaultWash().safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        val wide = maxWidth >= 680.dp || (maxWidth >= 500.dp && maxHeight < 500.dp)
        val compact = maxHeight < 600.dp
        val keypad = @Composable {
            PinKeypad(
                enabled = canEnter, digits = pin.length, action = if (saving) "Saving…" else step.action,
                keyHeight = if (compact) 48.dp else 60.dp,
                onDigit = {
                    if (pin.length < 4 && !saving) {
                        pin += it
                        error = ""
                    }
                },
                onDelete = { pin = pin.dropLast(1); error = "" },
                onBiometric = if (showBiometric) ({ promptBiometric(manual = true) }) else null,
                onSubmit = ::submit
            )
        }
        val intro = @Composable {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (changing) {
                    IconButton(onClick = { navController.popBackStack() }, enabled = !saving,
                        modifier = Modifier.align(Alignment.Start)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to settings")
                    }
                } else {
                    VaultWordmark()
                    Spacer(Modifier.height(if (compact) 16.dp else 32.dp))
                }
                AnimatedContent(targetState = step, label = "PIN instructions") { current ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(current.title, Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            when {
                                keyUnavailable -> "The secure PIN key is unavailable on this device."
                                requiresCredential && !credentialExists -> "Loading…"
                                else -> current.hint
                            },
                            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                PinDots(pin.length)
                Box(Modifier.heightIn(min = 28.dp).padding(top = 6.dp)) {
                    val message = error.ifBlank {
                        if (keyUnavailable && showBiometric) "Use the fingerprint button to verify your identity." else ""
                    }
                    if (message.isNotBlank()) {
                        Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center)
                    }
                }
            }
        }
        if (wide) {
            Row(
                Modifier.widthIn(max = 880.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Box(Modifier.weight(0.9f), contentAlignment = Alignment.Center) { intro() }
                Box(Modifier.weight(1.1f), contentAlignment = Alignment.Center) { keypad() }
            }
        } else {
            Column(
                Modifier.widthIn(max = 420.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                intro()
                keypad()
            }
        }
    }
}

@Composable
private fun PinKeypad(
    enabled: Boolean,
    digits: Int,
    action: String,
    keyHeight: Dp,
    onDigit: (String) -> Unit,
    onDelete: () -> Unit,
    onBiometric: (() -> Unit)?,
    onSubmit: () -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(4) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                repeat(3) { column ->
                    val key = row * 3 + column + 1
                    val tile = Modifier.weight(1f).heightIn(min = keyHeight)
                    when (key) {
                        10 -> if (onBiometric == null) Spacer(tile) else {
                            IconButton(onClick = onBiometric, modifier = tile) {
                                Icon(Icons.Default.Fingerprint, "Use biometric unlock", Modifier.size(30.dp),
                                    tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        12 -> IconButton(onClick = onDelete, enabled = enabled && digits > 0, modifier = tile) {
                            Icon(Icons.AutoMirrored.Filled.Backspace, "Delete last digit")
                        }
                        else -> {
                            val digit = if (key == 11) "0" else key.toString()
                            Surface(
                                onClick = { onDigit(digit) }, enabled = enabled && digits < 4,
                                modifier = tile.semantics { role = Role.Button },
                                shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(digit, Modifier.padding(vertical = 6.dp),
                                        style = MaterialTheme.typography.headlineSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
        Button(
            onClick = onSubmit, enabled = enabled && digits == 4,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = keyHeight),
            shape = RoundedCornerShape(18.dp)
        ) {
            Text(action, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun PinDots(filled: Int) {
    Row(Modifier.semantics {
        contentDescription = "PIN"
        stateDescription = "$filled of 4 digits entered"
        liveRegion = LiveRegionMode.Polite
    }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(4) { index ->
            val selected = index < filled
            val size by animateDpAsState(
                if (selected) 18.dp else 12.dp,
                animationSpec = spring(stiffness = Spring.StiffnessHigh), label = "PIN dot"
            )
            val color by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                label = "PIN digit entered"
            )
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(size).background(color, CircleShape))
            }
        }
    }
}
