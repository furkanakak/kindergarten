package app.kres.app

import androidx.compose.ui.text.intl.Locale
import app.kres.app.config.AppConfig
import app.kres.app.data.network.ApiClient
import app.kres.app.data.push.PushRegistration
import app.kres.app.data.push.PushTokenSource
import app.kres.shared.api.Api
import app.kres.app.data.repository.AuthRepository
import app.kres.app.data.repository.BrandingCache
import app.kres.app.data.repository.RemoteTextSource
import app.kres.app.data.repository.TextRepository
import app.kres.app.data.repository.ChildRepository
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.data.repository.CommunityRepository
import app.kres.app.data.repository.FeesRepository
import app.kres.app.data.repository.LegalRepository
import app.kres.app.data.repository.MediaRepository
import app.kres.app.data.repository.MessagesRepository
import app.kres.app.data.repository.RemoteStaffRepository
import app.kres.app.data.repository.StaffRepository
import app.kres.app.data.repository.NotificationsRepository
import app.kres.app.data.repository.RemoteAuthRepository
import app.kres.app.data.repository.RemoteChildRepository
import app.kres.app.data.repository.RemoteClassroomRepository
import app.kres.app.data.repository.RemoteCommunityRepository
import app.kres.app.data.repository.RemoteFeesRepository
import app.kres.app.data.repository.RemoteLegalRepository
import app.kres.app.data.repository.RemoteMediaRepository
import app.kres.app.data.repository.RemoteMessagesRepository
import app.kres.app.data.repository.RemoteNotificationsRepository
import app.kres.app.data.storage.CacheStore
import app.kres.app.data.storage.InMemoryCacheStore
import app.kres.app.data.storage.TokenStore
import app.kres.app.navigation.AppNavigator
import app.kres.app.session.SessionManager
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope

/**
 * Uygulamanın bağımlılıklarını bir kez kuran yer (elle bağımlılık enjeksiyonu).
 *
 * Platformlar yalnızca kendilerine özgü parçaları verir ([PlatformDependencies]); geri kalan her şey burada,
 * ortak kodda bağlanır. Bir katmanı değiştirmek (ör. sunucu yerine önbellekli bir kaynak) için
 * yalnızca buradaki ilgili satır değişir; ekranlar arayüzleri kullandığı için etkilenmez.
 */
class AppContainer(
    val config: AppConfig,
    platform: PlatformDependencies,
    scope: CoroutineScope = MainScope(),
) {
    private val api = ApiClient(platform.httpEngine, config.apiBaseUrl, platform.tokenStore)

    val authRepository: AuthRepository = RemoteAuthRepository(api)
    val legalRepository: LegalRepository = RemoteLegalRepository(api)
    val childRepository: ChildRepository = RemoteChildRepository(api)
    val classroomRepository: ClassroomRepository = RemoteClassroomRepository(api)
    val communityRepository: CommunityRepository = RemoteCommunityRepository(api)
    val mediaRepository: MediaRepository = RemoteMediaRepository(api)
    val feesRepository: FeesRepository = RemoteFeesRepository(api)
    val messagesRepository: MessagesRepository = RemoteMessagesRepository(api)
    val staffRepository: StaffRepository = RemoteStaffRepository(api)
    val profileRepository = app.kres.app.data.repository.ProfileRepository(api)
    val peopleRepository = app.kres.app.data.repository.PeopleRepository(api)
    val passwordResetRepository = app.kres.app.data.repository.PasswordResetRepository(api)
    val notificationsRepository: NotificationsRepository = RemoteNotificationsRepository(api)
    val homeworkRepository: app.kres.app.data.repository.HomeworkRepository = app.kres.app.data.repository.RemoteHomeworkRepository(api)
    val meetingsRepository = app.kres.app.data.repository.MeetingsRepository(api)
    val lessonPlanRepository: app.kres.app.data.repository.LessonPlanRepository = app.kres.app.data.repository.RemoteLessonPlanRepository(api)

    /** Yoklamanın anında kaydı ve çevrimdışı kuyruğu (uygulama boyunca tek). */
    val attendanceSaver = app.kres.app.data.repository.AttendanceSaver(classroomRepository, platform.cacheStore, scope)

    val brandingCache = BrandingCache(platform.cacheStore)
    val themePreference = app.kres.app.data.storage.ThemePreference(platform.cacheStore)

    /** Dil ve metinler: açılışta cihazdaki paket hemen uygulanır, sunucudan sonra tazelenir. */
    val texts = TextRepository(RemoteTextSource(api), platform.cacheStore, deviceLanguage = platform.deviceLanguage)
        .also { it.start() }

    val navigator = AppNavigator()

    val session = SessionManager(authRepository, platform.tokenStore, api.sessionExpired, scope)

    init {
        platform.pushTokens?.let { source ->
            PushRegistration(source) { api.send(Api.registerDevice, it) }.start(session.state, scope)
        }
    }
}

/** Her platformun kendi giriş noktasında (MainActivity, main.kt, MainViewController) verdiği parçalar. */
class PlatformDependencies(
    /** Ktor HTTP motoru: Android'de OkHttp, masaüstünde Java, iOS'ta Darwin. */
    val httpEngine: HttpClientEngine,
    /** Oturum anahtarının güvenli deposu. */
    val tokenStore: TokenStore,
    /** Marka ve dil paketi gibi gizli olmayan önbellek. */
    val cacheStore: CacheStore = InMemoryCacheStore(),
    /** Cihazın dili ("tr-TR", "en-US"); kullanıcı dil seçmediyse bununla başlanır. */
    val deviceLanguage: () -> String = { Locale.current.toLanguageTag() },
    /** Anlık bildirim token'ı; Firebase projesi açılana kadar yok (uygulama bildirimsiz çalışır). */
    val pushTokens: PushTokenSource? = null,
)
