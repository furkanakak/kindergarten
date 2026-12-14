package app.kres.app.ui.main

import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.mix
import app.kres.app.ui.design.NavItem
import app.kres.app.ui.design.FloatingNavBar
import app.kres.app.ui.design.FloatingNavBarHeight
import app.kres.app.ui.design.LocalBottomBarInset
import app.kres.app.ui.more.LanguageScreen
import app.kres.app.ui.common.AddActionOwners
import app.kres.app.ui.common.LocalAddActionOwners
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.NavFab
import app.kres.app.ui.design.Note
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import app.kres.app.ui.design.ToastHost
import app.kres.app.ui.design.ToastState
import app.kres.app.ui.design.boxShadow
import app.kres.app.ui.design.pressScale
import app.kres.app.ui.design.topInset
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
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
import app.kres.app.ui.calendar.MealListScreen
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
import app.kres.app.ui.staff.StaffDetailScreen
import app.kres.app.ui.people.ParentsScreen
import app.kres.app.ui.people.ParentDetailScreen
import app.kres.app.ui.people.ChildDetailScreen
import app.kres.shared.model.PhoneNumbers
import app.kres.app.ui.today.TodayScreen
import app.kres.shared.model.AccessRules
import app.kres.shared.model.MediaDto
import kotlin.reflect.KClass

/** Alt sekmeler. Hangilerinin görüneceği [tabsFor] içinde kullanıcının erişimine göre seçilir. */
enum class Tab(private val text: TextKey, val icon: KI, val route: Any) {
    TODAY(AppText.commonBugun, KI.Home, TodayRoute),
    CLASSROOM(AppText.mainSinif, KI.Att, ClassroomRoute),
    FEES(AppText.commonAidat, KI.Fee, FeesAdminRoute),
    FEED(AppText.feedAkis, KI.Feed, FeedRoute),
    CALENDAR(AppText.calendarTakvim, KI.Cal, CalendarRoute),
    MORE(AppText.moreMenu, KI.Menu, MoreRoute),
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
            composable<TodayRoute> {
                TodayScreen(
                    container,
                    access,
                    onOpenMedia = openMedia,
                    onNavigate = { route -> tabs.firstOrNull { it.route == route }?.let(onTabSelected) ?: navController.navigate(route) },
                )
            }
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
                MoreScreen(container, access, onNavigate = { navController.navigate(it) }, onSignOut = container.session::signOut)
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
            composable<PhoneChangeRoute> {
                PhoneChangeScreen(container, PhoneNumbers.countryForTimeZone(access.me.organization.timezone), onBack = back)
            }
            composable<PrivacyRoute> { ConsentScreen(container, mandatory = false, onBack = back) }
            composable<LanguageRoute> { LanguageScreen(container, onBack = back) }
            composable<ChildMedicationsRoute> { ChildMedicationsScreen(container, access, onBack = back) }
            composable<ChildVaccinationsRoute> { ChildVaccinationsScreen(container, access, onBack = back, onOpenPrivacy = { navController.navigate(PrivacyRoute) }) }
            composable<OwnFeesRoute> { OwnFeesScreen(container, access, onBack = back) }
            composable<StaffRoute> {
                StaffScreen(container, access, onBack = back, onOpen = { navController.navigate(StaffDetailRoute(it.id, it.displayName)) })
            }
            composable<StaffDetailRoute> { entry ->
                val route = entry.toRoute<StaffDetailRoute>()
                StaffDetailScreen(container, access, route.userId, route.name, onBack = back)
            }
            composable<ParentsRoute> {
                ParentsScreen(container, onBack = back, onOpen = { navController.navigate(ParentDetailRoute(it.userId, it.displayName)) })
            }
            composable<ParentDetailRoute> { entry ->
                val route = entry.toRoute<ParentDetailRoute>()
                ParentDetailScreen(
                    container, access, route.userId, route.name, onBack = back,
                    onOpenChild = { navController.navigate(ChildDetailRoute(it.participantId, "${it.firstName} ${it.lastName}")) },
                )
            }
            composable<ChildDetailRoute> { entry ->
                val route = entry.toRoute<ChildDetailRoute>()
                ChildDetailScreen(
                    container, access, route.participantId, route.name, onBack = back,
                    onOpenParent = { id, name -> navController.navigate(ParentDetailRoute(id, name)) },
                )
            }
            composable<MealListRoute> { MealListScreen(container, access, onBack = back) }
            composable<MediaViewerRoute> { entry -> MediaViewerScreen(entry.toRoute(), onBack = back) }
            composable<FeeChargesRoute> { entry ->
                val route = entry.toRoute<FeeChargesRoute>()
                FeeChargesScreen(container, route.periodId, route.periodName, onBack = back)
            }
        }
    }

    // Kendi ekleme düğmesi olan ekran açıkken hızlı işlem düğmesi gizlenir: bir ekranda iki "+" olmaz (bkz. ClaimAddAction).
    val addOwners = remember { AddActionOwners() }

    // Üstteki çocuk / kurum seçicisi yalnız sekme köklerinde görünür; alt sayfalar seçili çocukla açılır.
    val switching by container.session.switching.collectAsStateWithLifecycle()
    val pickedContent = @Composable { modifier: Modifier ->
        val extra: (@Composable () -> Unit)? = if (currentTab != null && access.isGuardian) {
            {
                if (access.showContextPicker) {
                    ContextPicker(access, switching, onSelect = { container.session.selectChild(it.membershipId, it.childId) })
                }
                PendingChildInvites(container, access)
            }
        } else if (currentTab != null && access.showContextPicker) {
            { ContextPicker(access, switching, onSelect = { container.session.selectChild(it.membershipId, it.childId) }) }
        } else null
        CompositionLocalProvider(
            app.kres.app.ui.common.LocalPageHeaderExtra provides extra,
            LocalAddActionOwners provides addOwners,
        ) {
            content(modifier)
        }
    }

    // Oturum açıkken gelen kısa notlar (ör. kurum geçişi yapılamadı, bir kurumdaki erişim kapandı).
    val notice by container.session.notice.collectAsStateWithLifecycle()
    val toast = remember { ToastState() }
    LaunchedEffect(notice) {
        // Oturum kapanırken bırakılan not (ör. kurum askıya alındı) giriş ekranınındır; burada tüketilmez.
        if (notice != null && container.session.state.value is SessionState.SignedIn) {
            container.session.noticeShown()
            toast.show(notice!!, KI.Bell)
        }
    }

    // Alt menünün artısı: erişime göre seçilmiş hızlı işlemler (her birinin menüde de kendi ekranı var).
    var quickOpen by remember { mutableStateOf(false) }
    val quick = quickActionsFor(access)
    val showQuick = quick.isNotEmpty() && !addOwners.claimed
    val go: (Any) -> Unit = { route ->
        quickOpen = false
        val tab = tabs.firstOrNull { it.route == route }
        if (tab != null) onTabSelected(tab) else navController.navigate(route)
    }

    Box(Modifier.fillMaxSize().background(LocalSekerBulut.current.bg)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 840.dp
            val showNavigation = currentTab != null && tabs.size > 1
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    if (showNavigation) {
                        SideRail(tabs, currentTab, onTabSelected, onQuick = { quickOpen = true }.takeIf { showQuick })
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
                        if (showQuick) {
                            // FAB: barın sağ üstünde, 12 yukarıda. Ekranın kendi düğmesi varsa onun yerine o durur.
                            NavFab(
                                open = quickOpen,
                                onClick = { quickOpen = !quickOpen },
                                label = AppText.designHizliIslemler(),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .navigationBarsPadding()
                                    .padding(end = 20.dp, bottom = 16.dp + 58.dp + 12.dp),
                            )
                        }
                    }
                }
            }
        }
        ToastHost(toast, topInset())
        KSheet(visible = quickOpen, onDismiss = { quickOpen = false }, title = AppText.designHizliIslemler()) {
            quick.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { q -> QuickButton(q, Modifier.weight(1f)) { go(q.route) } }
                    repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                }
            }
            Note(AppText.designHizliIslemNotu(), center = true)
        }
    }
}

/** Hızlı işlem: ikon, ad ve açılacak ekran. */
private data class Quick(val icon: KI, val label: String, val route: Any)

/** Veli için günlük işler (mesaj, ilaç, aşı, aidat, anket), personel için paylaşım ve yönetim işleri. */
private fun quickActionsFor(access: Access): List<Quick> = buildList {
    if (access.showMessages) add(Quick(KI.Msg, AppText.commonMesajlar(), MessagesRoute))
    if (access.showFeed && !access.isGuardian && (access.canPublish || access.canUploadMedia)) add(Quick(KI.Ann, AppText.feedAkis(), FeedRoute))
    if (access.showCalendar && !access.isGuardian) add(Quick(KI.Cal, AppText.calendarTakvim(), CalendarRoute))
    if (access.showChildMedications) add(Quick(KI.Med, AppText.commonIlacTalimatlari(), ChildMedicationsRoute))
    if (access.showChildVaccinations) add(Quick(KI.Vac, AppText.commonAsiKarti(), ChildVaccinationsRoute))
    if (access.showOwnFees) add(Quick(KI.Fee, AppText.commonAidat(), OwnFeesRoute))
    if (access.showPolls) add(Quick(KI.Poll, AppText.commonAnketler(), PollsRoute))
    if (access.showFeesAdmin && !access.isGuardian) add(Quick(KI.Fee, AppText.commonAidatYonetimi(), FeesAdminRoute))
    if (access.showStaff) add(Quick(KI.Users, AppText.commonPersonel(), StaffRoute))
    add(Quick(KI.Bell, AppText.commonBildirimler(), NotificationsRoute))
}.take(9)

/** `.qbt`: 52'lik beyaz kutuda 30'luk ikon, altında Baloo 13 ad; zemin modül renginin %6'sı. */
@Composable
private fun QuickButton(q: Quick, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    val cx = moduleColor(q.icon)
    val outer = RoundedCornerShape(22.dp)
    val inner = RoundedCornerShape(18.dp)
    androidx.compose.foundation.layout.Column(
        modifier
            .clip(outer)
            .background(mix(cx, 0.06f, t.surface))
            .pressScale(0.94f, onClick)
            .padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(52.dp).boxShadow(inner, cx, blur = 12.dp, offsetY = 6.dp, spread = (-8).dp).clip(inner).background(t.surface),
            contentAlignment = Alignment.Center,
        ) { KIcon(q.icon, size = 30.dp) }
        Text(q.label, style = KresType.quickLabel.copy(fontSize = 13.sp), color = t.ink, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** Geniş ekranın sol menüsü: aynı cam yüzey, dikey; seçili sekmenin ikonu marka tonunda yuvarlakta. */
@Composable
private fun SideRail(tabs: List<Tab>, current: Tab?, onSelect: (Tab) -> Unit, onQuick: (() -> Unit)?) {
    val t = LocalSekerBulut.current
    val brand = LocalBrand.current
    val shape = RoundedCornerShape(29.dp)
    Box(Modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding().padding(start = 16.dp, top = 16.dp, bottom = 16.dp)) {
        androidx.compose.foundation.layout.Column(
            Modifier
                .width(84.dp)
                .fillMaxHeight()
                .boxShadow(shape, t.deepShadow.copy(alpha = 0.35f), blur = 24.dp, offsetY = 10.dp, spread = (-14).dp)
                .clip(shape)
                .background(t.surface)
                .padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Her sekme 60 yüksekliğinde (ekran görüntüsü turu da bu ölçüyle dokunur).
            tabs.forEach { tab ->
                val on = tab == current
                androidx.compose.foundation.layout.Column(
                    Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .selectable(on, onClick = { onSelect(tab) }, role = Role.Tab)
                        .padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(if (on) brand.soft else androidx.compose.ui.graphics.Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        KIcon(tab.icon, size = 24.dp, desaturate = if (on) 1f else 0.35f)
                    }
                    Text(tab.title, style = KresType.quickLabel, color = if (on) brand.ink else t.muted, maxLines = 1)
                }
            }
            if (onQuick != null) {
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                NavFab(open = false, onClick = onQuick, label = AppText.designHizliIslemler())
            }
        }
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
