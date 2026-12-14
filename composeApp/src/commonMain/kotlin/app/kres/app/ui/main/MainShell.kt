package app.kres.app.ui.main

import app.kres.app.ui.design.NavItem
import app.kres.app.ui.design.FloatingNavBar
import app.kres.app.ui.design.FloatingNavBarHeight
import app.kres.app.ui.design.LocalBottomBarInset
import app.kres.app.ui.more.LanguageScreen
import app.kres.shared.i18n.TextKey
import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.kres.app.AppContainer
import app.kres.app.session.Access
import app.kres.app.session.SessionState
import app.kres.app.ui.calendar.CalendarScreen
import app.kres.app.ui.classroom.ClassroomScreen
import app.kres.app.ui.consent.ConsentScreen
import app.kres.app.ui.feed.FeedScreen
import app.kres.app.ui.fees.FeeChargesScreen
import app.kres.app.ui.fees.FeesAdminScreen
import app.kres.app.ui.fees.OwnFeesScreen
import app.kres.app.ui.health.ChildMedicationsScreen
import app.kres.app.ui.health.ChildVaccinationsScreen
import app.kres.app.ui.media.MediaViewerScreen
import app.kres.app.ui.media.toViewerRoute
import app.kres.app.ui.messages.ConversationScreen
import app.kres.app.ui.messages.ThreadsScreen
import app.kres.app.ui.messages.titleFor
import app.kres.app.ui.more.MoreScreen
import app.kres.app.ui.more.PhoneChangeScreen
import app.kres.app.ui.auth.InviteScreen
import app.kres.app.ui.notifications.NotificationsScreen
import app.kres.app.ui.polls.PollsScreen
import app.kres.app.ui.staff.StaffScreen
import app.kres.app.ui.today.TodayScreen
import app.kres.shared.model.AccessRules
import app.kres.shared.model.MediaDto
import kotlin.reflect.KClass

/** Alt sekmeler. Hangilerinin görüneceği [tabsFor] içinde kullanıcının erişimine göre seçilir. */
enum class Tab(private val text: TextKey, val icon: ImageVector, val route: Any) {
    TODAY(AppText.commonBugun, Icons.Filled.Home, TodayRoute),
    CLASSROOM(AppText.mainSinif, Icons.Filled.Face, ClassroomRoute),
    FEES(AppText.commonAidat, Icons.Filled.ShoppingCart, FeesAdminRoute),
    FEED(AppText.feedAkis, Icons.Filled.Star, FeedRoute),
    CALENDAR(AppText.calendarTakvim, Icons.Filled.DateRange, CalendarRoute),
    MORE(AppText.moreDaha, Icons.Filled.Menu, MoreRoute),
    ;

    /** Dil paketinden; dil değişince sekme adı da değişir. */
    val title: String get() = text()
}

/**
 * Veli: Bugün · Akış · Takvim · Daha
 * Öğretmen / yönetici / servis: Sınıf · Akış · Takvim · Daha
 * Yalnızca aidat izni olan personel (muhasebe): Aidat · Akış · Takvim · Daha
 * Kapalı modüllerin sekmesi görünmez.
 */
fun tabsFor(access: Access): List<Tab> = buildList {
    if (access.showChildToday) add(Tab.TODAY)
    // Muhasebenin asıl işi aidat: sekmesi başta durur. Müdür ve öğretmen aidata "Daha fazla"dan ulaşır.
    val feesFirst = !access.isGuardian && access.role !in AccessRules.CLASSROOM && access.showFeesAdmin
    if (feesFirst) add(Tab.FEES)
    if (access.showClassroom) add(Tab.CLASSROOM)
    if (access.showFeed) add(Tab.FEED)
    if (access.showCalendar) add(Tab.CALENDAR)
    add(Tab.MORE)
}

/**
 * Oturum açıkken görünen kabuk: sekmeler ve ekranlar arası geçiş.
 * Geniş ekranda (tablet, masaüstü) sekmeler solda dikey, telefonda altta durur.
 */
@Composable
fun MainShell(container: AppContainer, access: Access) {
    val navController = rememberNavController()
    val tabs = tabsFor(access)
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val currentTab = tabs.firstOrNull { tab -> destination?.hierarchy?.any { it.hasRoute(tab.route::class as KClass<*>) } == true }
    val onTabSelected: (Tab) -> Unit = { tab -> navController.navigateToTab(tab) }
    val back: () -> Unit = { navController.popBackStack() }
    val openMedia: (MediaDto) -> Unit = { navController.navigate(it.toViewerRoute(access.timeZone)) }

    // Ekran dışından gelen gezinme istekleri (bildirime dokunma, derin bağlantı); bkz. AppNavigator.
    LaunchedEffect(navController) {
        container.navigator.requests.collect { route ->
            container.navigator.handled()
            navController.navigate(route)
        }
    }

    val content = @Composable { modifier: Modifier ->
        NavHost(navController, startDestination = tabs.first().route, modifier = modifier) {
            composable<TodayRoute> { TodayScreen(container, access, onOpenMedia = openMedia) }
            composable<ClassroomRoute> { ClassroomScreen(container, access) }
            composable<FeesAdminRoute> {
                FeesAdminScreen(
                    container,
                    onBack = if (currentTab == Tab.FEES) null else back,
                    onOpenPeriod = { navController.navigate(FeeChargesRoute(it.id, it.name)) },
                )
            }
            composable<FeedRoute> { FeedScreen(container, access, onOpenMedia = openMedia) }
            composable<CalendarRoute> { CalendarScreen(container, access) }
            composable<MoreRoute> {
                MoreScreen(access, onNavigate = { navController.navigate(it) }, onSignOut = container.session::signOut)
            }

            composable<PollsRoute> { PollsScreen(container, access, onBack = back) }
            composable<MessagesRoute> {
                ThreadsScreen(container, access, onBack = back, onOpenThread = { navController.navigate(ConversationRoute(it.id, it.titleFor(access))) })
            }
            composable<ConversationRoute> { entry ->
                val route = entry.toRoute<ConversationRoute>()
                ConversationScreen(container, access, route.threadId, route.title, onBack = back)
            }
            composable<NotificationsRoute> { NotificationsScreen(container, access, onBack = back, onNavigate = { navController.navigate(it) }) }
            composable<AddChildRoute> {
                // Çocuk eklenince oturum yeni bağlamla yeniden kurulur (başka kurumsa kabuk da yenilenir).
                InviteScreen(container, onBack = back, signedIn = true, onAccepted = back)
            }
            composable<PhoneChangeRoute> { PhoneChangeScreen(container, onBack = back) }
            composable<PrivacyRoute> { ConsentScreen(container, mandatory = false, onBack = back) }
            composable<LanguageRoute> { LanguageScreen(container, onBack = back) }
            composable<ChildMedicationsRoute> { ChildMedicationsScreen(container, access, onBack = back) }
            composable<ChildVaccinationsRoute> { ChildVaccinationsScreen(container, access, onBack = back, onOpenPrivacy = { navController.navigate(PrivacyRoute) }) }
            composable<OwnFeesRoute> { OwnFeesScreen(container, access, onBack = back) }
            composable<StaffRoute> { StaffScreen(container, access, onBack = back) }
            composable<MediaViewerRoute> { entry -> MediaViewerScreen(entry.toRoute(), onBack = back) }
            composable<FeeChargesRoute> { entry ->
                val route = entry.toRoute<FeeChargesRoute>()
                FeeChargesScreen(container, route.periodId, route.periodName, onBack = back)
            }
        }
    }

    // Üstteki çocuk / kurum seçicisi yalnız sekme köklerinde görünür; alt sayfalar seçili çocukla açılır.
    val switching by container.session.switching.collectAsStateWithLifecycle()
    val pickedContent = @Composable { modifier: Modifier ->
        Column(modifier) {
            if (access.showContextPicker && currentTab != null) {
                ContextPicker(access, switching, onSelect = { container.session.selectChild(it.membershipId, it.childId) })
            }
            if (currentTab != null) PendingChildInvites(container, access)
            content(Modifier.weight(1f))
        }
    }

    // Oturum açıkken gelen kısa notlar (ör. kurum geçişi yapılamadı, bir kurumdaki erişim kapandı).
    val notice by container.session.notice.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        // Oturum kapanırken bırakılan not (ör. kurum askıya alındı) giriş ekranınındır; burada tüketilmez.
        if (notice != null && container.session.state.value is SessionState.SignedIn) {
            container.session.noticeShown()
            snackbar.showSnackbar(notice!!)
        }
    }

    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 840.dp
            val showNavigation = currentTab != null && tabs.size > 1
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    if (showNavigation) {
                        NavigationRail(Modifier.padding(top = 8.dp)) {
                            tabs.forEach { tab ->
                                NavigationRailItem(
                                    selected = tab == currentTab,
                                    onClick = { onTabSelected(tab) },
                                    icon = { Icon(tab.icon, contentDescription = null) },
                                    label = { Text(tab.title) },
                                )
                            }
                        }
                    }
                    pickedContent(Modifier.weight(1f))
                }
            } else {
                // Cam alt menü içeriğin üstünde yüzer; sayfalar LocalBottomBarInset kadar alttan boşluk bırakır.
                Box(Modifier.fillMaxSize()) {
                    val inset = if (showNavigation) {
                        FloatingNavBarHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    } else {
                        0.dp
                    }
                    CompositionLocalProvider(LocalBottomBarInset provides inset) {
                        pickedContent(Modifier.fillMaxSize())
                    }
                    if (showNavigation) {
                        FloatingNavBar(
                            items = tabs.map { NavItem(it.icon, it.title) },
                            selected = tabs.indexOf(currentTab).coerceAtLeast(0),
                            onSelect = { onTabSelected(tabs[it]) },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
    }
}

/** Sekmeler arası geçiş: her sekme kendi geçmişini korur, aynı sekmeye iki kez basınca yığın büyümez. */
private fun NavHostController.navigateToTab(tab: Tab) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
