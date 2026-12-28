package com.seyone22.cook

import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.seyone22.cook.ui.AppViewModelProvider
import com.seyone22.cook.ui.common.CookFAB
import com.seyone22.cook.ui.common.CookNavBar
import com.seyone22.cook.ui.navigation.CookNavHost
import com.seyone22.cook.ui.screen.crud.recipe.ImportRecipeDestination
import com.seyone22.cook.ui.screen.shoppingList.ShoppingListViewModel
import com.seyone22.cook.ui.screen.shoppingList.detail.ShoppingListDetailDestination
import com.seyone22.cook.ui.common.dialog.GenericDialog
import com.seyone22.cook.ui.common.dialog.ActiveTimersBottomSheet
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.ui.unit.dp

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
fun CookApp(
    navController: NavHostController = rememberNavController(),
    onCameraRequested: () -> Unit,
    sharedViewModel: SharedViewModel = viewModel(factory = AppViewModelProvider.Factory),
    shoppingListViewModel: ShoppingListViewModel = viewModel(factory = AppViewModelProvider.Factory),
    sharedText: String?,
    incomingBomUri: Uri? = null,
    onBomUriConsumed: () -> Unit = {},
) {
    val coroutineScope = rememberCoroutineScope()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    var topBarOperation: Int by remember { mutableIntStateOf(0) }
    var isSelected by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    var overlayShown by remember { mutableStateOf(false) }
    val loading by sharedViewModel.isLoading.collectAsState()

    val activeTimers by com.seyone22.cook.service.TimerService.activeTimers.collectAsState()
    var showActiveTimersDialog by remember { mutableStateOf(false) }

    val currentDialog by sharedViewModel.currentDialog
    currentDialog?.let {
        GenericDialog(dialogAction = it, onDismiss = { sharedViewModel.dismissDialog() })
    }

    LaunchedEffect(sharedText) {
        sharedText?.let { url ->
            if (url.startsWith("http")) {
                sharedViewModel.setLoading(true) // show loader
                val success = sharedViewModel.importAndSaveRecipe(url)
                sharedViewModel.setLoading(false) // hide loader
                if (success) {
                    navController.navigate(ImportRecipeDestination.route)
                } else {
                    Toast.makeText(
                        context, "Failed to fetch recipe from shared URL", Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    LaunchedEffect(incomingBomUri) {
        incomingBomUri?.let { uri ->
            sharedViewModel.setLoading(true)
            shoppingListViewModel.importCookBom(
                context = context,
                uri = uri,
                onImported = { listId ->
                    sharedViewModel.setLoading(false)
                    onBomUriConsumed()
                    Toast.makeText(context, "Imported .cookbom shopping list!", Toast.LENGTH_SHORT).show()
                    navController.navigate("${ShoppingListDetailDestination.route}/$listId")
                },
                onError = { msg ->
                    sharedViewModel.setLoading(false)
                    onBomUriConsumed()
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                CookNavBar(
                    currentActivity = navBackStackEntry?.destination?.route,
                    navigateToScreen = { screen -> navController.navigate(screen) },
                    visible = !overlayShown
                )
            },
            floatingActionButton = {
                CookFAB(
                    currentActivity = navBackStackEntry?.destination?.route,
                    navigateToScreen = { screen -> navController.navigate(screen) },
                    visible = !overlayShown
                )
            }) { innerPadding ->
            CookNavHost(
                snackbarHostState = snackbarHostState,
                navController = navController,
                innerPadding = innerPadding,
                setOverlayStatus = {
                    Log.d("TAG", "CookApp: $it")
                    overlayShown = it
                },
            )
        }

        // Floating Pill
        if (activeTimers.isNotEmpty()) {
            val soonest = activeTimers.filter { !it.isRinging && it.isRunning }
                .minByOrNull { it.remainingSeconds }
                ?: activeTimers.firstOrNull()

            if (soonest != null) {
                val anyRinging = activeTimers.any { it.isRinging }
                val displayTime = if (soonest.isRinging) "Done!" else formatAppTime(soonest.remainingSeconds)
                val pillText = if (activeTimers.size == 1) {
                    "${soonest.label}: $displayTime"
                } else {
                    "${activeTimers.size} Timers (${soonest.label}: $displayTime)"
                }

                val infiniteTransition = rememberInfiniteTransition(label = "pillPulse")
                val animatedPillColor = infiniteTransition.animateColor(
                    initialValue = MaterialTheme.colorScheme.errorContainer,
                    targetValue = MaterialTheme.colorScheme.error,
                    animationSpec = infiniteRepeatable(
                        animation = tween(800, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "pulseColor"
                )
                val pillColor = if (anyRinging) animatedPillColor.value else MaterialTheme.colorScheme.primaryContainer
                val contentColor = if (anyRinging) {
                    MaterialTheme.colorScheme.onError
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 48.dp)
                        .statusBarsPadding()
                ) {
                    Surface(
                        onClick = { showActiveTimersDialog = true },
                        color = pillColor,
                        contentColor = contentColor,
                        shape = RoundedCornerShape(24.dp),
                        tonalElevation = 6.dp,
                        shadowElevation = 8.dp,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (anyRinging) Icons.Default.NotificationsActive else Icons.Default.Alarm,
                                contentDescription = "Active Timer",
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = pillText,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }

        if (showActiveTimersDialog) {
            ActiveTimersBottomSheet(
                activeTimers = activeTimers,
                onDismissRequest = { showActiveTimersDialog = false }
            )
        }

        if (loading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }
        }
    }
}

private fun formatAppTime(secondsLeft: Long): String {
    val h = secondsLeft / 3600
    val m = (secondsLeft % 3600) / 60
    val s = secondsLeft % 60
    return if (h > 0) {
        String.format("%02d:%02d:%02d", h, m, s)
    } else {
        String.format("%02d:%02d", m, s)
    }
}
