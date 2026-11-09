package com.sparecode.app.ui

import com.sparecode.app.ui.intro.markIntroSeen
import com.sparecode.app.ui.intro.introSeen
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sparecode.app.data.LocalAppConfig
import com.sparecode.app.payments.RazorpayCheckout
import com.sparecode.app.ui.activity.PurchasesScreen
import com.sparecode.app.ui.admin.AdminScreen
import com.sparecode.app.ui.ai.AiSearchScreen
import com.sparecode.app.ui.activity.SellingScreen
import com.sparecode.app.ui.auth.AuthScreen
import com.sparecode.app.ui.auth.AuthViewModel
import com.sparecode.app.ui.components.StatusBarIcons
import com.sparecode.app.ui.home.BrandScreen
import com.sparecode.app.ui.home.HomeScreen
import com.sparecode.app.ui.intro.IntroScreen
import com.sparecode.app.ui.profile.BrandPartnerScreen
import com.sparecode.app.ui.profile.PayoutScreen
import com.sparecode.app.ui.profile.ProfileScreen
import com.sparecode.app.ui.reels.ReelsScreen
import com.sparecode.app.ui.sell.SellScreen
import com.sparecode.app.ui.trade.ListingDetailScreen
import com.sparecode.app.ui.trade.OrderScreen

private const val Home = "home"

/** Screens that draw their own header edge to edge; everything else gets a back bar. */
private val Headerless = setOf(Home, "reels")

private val Titles = mapOf(
    "ai" to "SpareCode AI", "profile" to "Profile", "purchases" to "My purchases", "selling" to "My listings", "sell" to "Sell a coupon",
    "listing" to "Coupon", "order" to "Your coupon", "brand" to "Brand",
    "payout" to "UPI payouts", "partner" to "Brand partners", "admin" to "Admin console",
)

@Composable
fun SpareCodeApp(authVm: AuthViewModel = viewModel()) {
    val user by authVm.user.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Plays on first launch only (and not again after rotation).
    var introDone by rememberSaveable { mutableStateOf(introSeen(context)) }

    Crossfade(
        when {
            !introDone && LocalAppConfig.current.introEnabled -> "intro"
            user == null -> "auth"
            else -> "main"
        },
        animationSpec = tween(500),
        label = "root",
    ) { screen ->
        when (screen) {
            "intro" -> IntroScreen(onFinished = {
                if (!introDone) markIntroSeen(context)
                introDone = true
            })
            "auth" -> {
                StatusBarIcons(onDark = true)
                AuthScreen(authVm)
            }
            else -> MainScreen(onSignOut = { authVm.signOut(context) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(onSignOut: () -> Unit, vm: MarketViewModel = viewModel()) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route?.substringBefore('?')?.substringBefore('/') ?: Home
    val headerless = route in Headerless
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val themeColor = "#5B3DF5"

    // Home and reels manage their own status bar colours.
    if (route != "reels" && route != Home) StatusBarIcons(onDark = false)

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.messageShown() }
    }
    LaunchedEffect(Unit) {
        vm.checkoutRequests.collect { session ->
            if (activity != null) RazorpayCheckout.open(activity, session, themeColor)
            else vm.showMessage("Couldn't open payment. Please try again.")
        }
    }
    LaunchedEffect(Unit) {
        vm.purchased.collect { p ->
            nav.navigate("order/${p.orderId}?pending=${p.pending}") { popUpTo(Home) }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            if (!headerless) TopAppBar(
                title = { Text(Titles[route].orEmpty(), style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    // Goes through the dispatcher so screens' BackHandlers (e.g. discard a draft) apply here too.
                    IconButton(onClick = { backDispatcher?.onBackPressed() ?: nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        NavHost(
            nav,
            startDestination = Home,
            modifier = Modifier.padding(padding).let { if (headerless) it else it.navigationBarsPadding() },
            // Screens slide in from the right and fade, like modern apps.
            enterTransition = { fadeIn(tween(250)) + slideInHorizontally(tween(300)) { it / 8 } },
            exitTransition = { fadeOut(tween(200)) },
            popEnterTransition = { fadeIn(tween(250)) },
            popExitTransition = { fadeOut(tween(200)) + slideOutHorizontally(tween(300)) { it / 8 } },
        ) {
            composable(Home) {
                HomeScreen(
                    vm,
                    onOpenListing = { nav.navigate("listing/$it") },
                    onOpenBrand = { nav.navigate("brand/$it") },
                    onOpenReels = { start -> nav.navigate(if (start != null) "reels?start=$start" else "reels") },
                    onOpenProfile = { nav.navigate("profile") },
                    onOpenAi = { nav.navigate("ai") },
                    onSearch = { q -> nav.navigate("ai?q=${Uri.encode(q)}") },
                    onSell = { nav.navigate("sell") },
                )
            }
            composable(
                "ai?q={q}",
                arguments = listOf(navArgument("q") { type = NavType.StringType; nullable = true }),
            ) { entry ->
                AiSearchScreen(vm, entry.arguments?.getString("q"), onOpenListing = { nav.navigate("listing/$it") })
            }
            composable(
                "reels?start={start}",
                arguments = listOf(navArgument("start") { type = NavType.StringType; nullable = true }),
                enterTransition = { fadeIn(tween(300)) + scaleIn(tween(300), initialScale = 0.92f) },
                popExitTransition = { fadeOut(tween(250)) + scaleOut(tween(250), targetScale = 0.92f) },
            ) { entry ->
                ReelsScreen(
                    vm,
                    startId = entry.arguments?.getString("start"),
                    onOpenListing = { nav.navigate("listing/$it") },
                    onBack = { nav.popBackStack() },
                )
            }
            composable("profile") {
                ProfileScreen(
                    vm,
                    onBuy = { nav.navigate("purchases") },
                    onSell = { nav.navigate("selling") },
                    onPayouts = { nav.navigate("payout") },
                    onBrandPartner = { nav.navigate("partner") },
                    onAdmin = { nav.navigate("admin") },
                    onSignOut = onSignOut,
                )
            }
            composable("purchases") {
                PurchasesScreen(vm, onOpenOrder = { nav.navigate("order/$it") }, onBrowse = { nav.popBackStack(Home, false) })
            }
            composable("selling") {
                SellingScreen(
                    vm,
                    onSellNew = { nav.navigate("sell") },
                    onOpenListing = { nav.navigate("listing/$it") },
                    onOpenOrder = { nav.navigate("order/$it") },
                    onPayouts = { nav.navigate("payout") },
                )
            }
            composable(
                "sell?brandId={brandId}",
                arguments = listOf(navArgument("brandId") { type = NavType.StringType; nullable = true }),
            ) { entry ->
                SellScreen(
                    vm, presetBrandId = entry.arguments?.getString("brandId"),
                    onListed = { nav.showSelling() }, onDiscard = { nav.popBackStack() },
                )
            }
            composable("listing/{id}") { entry ->
                ListingDetailScreen(
                    vm, entry.arguments?.getString("id").orEmpty(),
                    onRemoved = { nav.popBackStack() }, onBack = { nav.popBackStack() },
                )
            }
            composable(
                "order/{id}?pending={pending}",
                arguments = listOf(navArgument("pending") { type = NavType.BoolType; defaultValue = false }),
            ) { entry ->
                OrderScreen(
                    vm, entry.arguments?.getString("id").orEmpty(),
                    pending = entry.arguments?.getBoolean("pending") == true, onBack = { nav.popBackStack() },
                )
            }
            composable("brand/{id}") { entry ->
                BrandScreen(vm, entry.arguments?.getString("id").orEmpty(), onOpenListing = { nav.navigate("listing/$it") })
            }
            composable(
                "payout?brandId={brandId}",
                arguments = listOf(navArgument("brandId") { type = NavType.StringType; nullable = true }),
            ) { entry ->
                PayoutScreen(vm, entry.arguments?.getString("brandId"), onDone = { nav.popBackStack() })
            }
            composable("admin") {
                AdminScreen(vm, onOpenListing = { nav.navigate("listing/$it") })
            }
            composable("partner") {
                BrandPartnerScreen(
                    vm,
                    onAddVoucher = { nav.navigate("sell?brandId=$it") },
                    onBrandPayout = { nav.navigate("payout?brandId=$it") },
                    onOpenListing = { nav.navigate("listing/$it") },
                )
            }
        }
    }
}

/** After listing, land on the Sell overview without stacking a second copy of it. */
private fun NavHostController.showSelling() {
    if (!popBackStack("selling", inclusive = false)) {
        navigate("selling") { popUpTo(Home) }
    }
}
