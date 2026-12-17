package com.mydocvault.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.ui.res.painterResource
import com.mydocvault.R
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.mydocvault.ui.navigation.NavRoutes
import com.mydocvault.ui.theme.vaultWash
import com.mydocvault.viewmodel.AuthViewModel

@Composable
fun SplashScreen(navController: NavController, viewModel: AuthViewModel = hiltViewModel()) {
    LaunchedEffect(Unit) {
        val mode = viewModel.startMode()
        navController.navigate(if (mode == "guide") NavRoutes.Onboarding else "${NavRoutes.Pin}?mode=$mode") {
            popUpTo(NavRoutes.Splash) { inclusive = true }
        }
    }
    Box(Modifier.fillMaxSize().vaultWash().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        VaultWordmark(large = true)
    }
}

@Composable
internal fun VaultWordmark(modifier: Modifier = Modifier, showIcon: Boolean = true, large: Boolean = false) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showIcon) {
            Icon(painterResource(R.drawable.ic_vault_monochrome), null,
                Modifier.size(if (large) 38.dp else 28.dp).scale(1.8f),
                tint = MaterialTheme.colorScheme.primary)
        }
        Text("MyDocuVault",
            style = if (large) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
