package com.mydocvault.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.mydocvault.R
import com.mydocvault.ui.navigation.NavRoutes
import com.mydocvault.ui.theme.vaultWash
import com.mydocvault.viewmodel.AuthViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal enum class GuidePage(val title: Int, val body: Int) {
    Filing(R.string.guide_file_title, R.string.guide_file_body),
    Reading(R.string.guide_read_title, R.string.guide_read_body),
    Lock(R.string.guide_lock_title, R.string.guide_lock_body);

    val route get() = "guide/${name.lowercase(java.util.Locale.ROOT)}"
}

@Composable
internal fun OnboardingScreen(
    navController: NavController,
    page: GuidePage,
    viewModel: AuthViewModel = hiltViewModel()
) {
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val finish = {
        if (!busy) {
            busy = true
            failed = false
            scope.launch {
                try {
                    viewModel.completeOnboarding()
                    navController.navigate("${NavRoutes.Pin}?mode=create") {
                        popUpTo(NavRoutes.Onboarding) { inclusive = true }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: java.io.IOException) {
                    failed = true
                } finally {
                    busy = false
                }
            }
        }
    }
    GuideContent(page, busy, onBack = { navController.popBackStack() }, onSkip = finish,
        onNext = {
            val next = GuidePage.entries.getOrNull(page.ordinal + 1)
            if (next == null) finish() else navController.navigate(next.route) { launchSingleTop = true }
        }, failed = failed)
}

@Composable
internal fun GuideContent(
    page: GuidePage,
    busy: Boolean,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onNext: () -> Unit,
    failed: Boolean = false
) {
    BoxWithConstraints(
        Modifier.fillMaxSize().vaultWash().safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        val wide = maxWidth >= 600.dp || (maxHeight < 440.dp && maxWidth >= 480.dp)
        val inset = if (maxWidth < 360.dp) 16.dp else 24.dp
        Column(
            Modifier.widthIn(max = if (wide) 920.dp else 540.dp)
                .fillMaxSize().padding(horizontal = inset)
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (page != GuidePage.Filing) {
                    IconButton(onClick = onBack, enabled = !busy) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.guide_back))
                    }
                }
                VaultWordmark(Modifier.weight(1f), showIcon = page == GuidePage.Filing)
                if (page != GuidePage.Lock) {
                    TextButton(onClick = onSkip, enabled = !busy) {
                        Text(stringResource(R.string.guide_skip))
                    }
                }
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                if (wide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        GuideProgress(page, Modifier.weight(0.36f))
                        GuideDetails(page, Modifier.weight(0.64f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                        GuideProgress(page)
                        GuideDetails(page)
                    }
                }
            }
            if (failed) {
                Text(stringResource(R.string.guide_error), color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            Button(
                onClick = onNext,
                enabled = !busy,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.align(Alignment.End).widthIn(max = if (wide) 360.dp else 540.dp)
                    .fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 56.dp)
            ) {
                Text(stringResource(if (page == GuidePage.Lock) R.string.guide_pin else R.string.guide_next),
                    style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(12.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun GuideProgress(page: GuidePage, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.guide_step, page.ordinal + 1, GuidePage.entries.size),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth().progressSemantics((page.ordinal + 1f) / GuidePage.entries.size),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GuidePage.entries.forEach { step ->
                Spacer(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(
                    if (step.ordinal <= page.ordinal) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant))
            }
        }
    }
}

@Composable
private fun GuideDetails(page: GuidePage, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(page.title), Modifier.semantics { heading() },
            color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.displaySmall)
        Text(stringResource(page.body), style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column {
                when (page) {
                    GuidePage.Filing -> {
                        GuideTip(Icons.Default.Add, R.string.guide_import, R.string.guide_import_tip)
                        GuideTip(Icons.Default.Folder, R.string.guide_folder, R.string.guide_folder_tip, last = true)
                    }
                    GuidePage.Reading -> {
                        GuideTip(Icons.Default.OfflinePin, R.string.guide_offline, R.string.guide_offline_tip)
                        GuideTip(Icons.Default.FileOpen, R.string.guide_open, R.string.guide_open_tip, last = true)
                    }
                    GuidePage.Lock -> {
                        GuideTip(Icons.Default.Fingerprint, R.string.guide_biometric, R.string.guide_biometric_tip)
                        GuideTip(Icons.Default.Lock, R.string.guide_change, R.string.guide_change_tip, last = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideTip(icon: ImageVector, title: Int, body: Int, last: Boolean = false) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    val angle by animateFloatAsState(if (expanded) 180f else 0f, label = "Tip disclosure")
    val status = stringResource(if (expanded) R.string.guide_expanded else R.string.guide_collapsed)
    Surface(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth().semantics {
        stateDescription = status
    }) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Default.ExpandMore, null, Modifier.rotate(angle),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AnimatedVisibility(visible = expanded) {
                Text(stringResource(body), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (!last) HorizontalDivider(Modifier.padding(start = 50.dp), color = MaterialTheme.colorScheme.outlineVariant)
}
