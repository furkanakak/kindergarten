package app.kres.app.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.PickedFile
import app.kres.app.data.repository.ProfileRepository
import app.kres.app.session.Access
import app.kres.app.session.SessionManager
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.pressScale
import app.kres.app.ui.media.rememberMediaPicker
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText
import app.kres.shared.model.ImageRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Kişinin kendi profil fotoğrafı (personel ve veli). Yalnızca kendi fotoğrafını koyar ya da kaldırır; sunucu yüklemeyi
 * oturumdaki kişiye yazar. Bitince oturum yenilenir, fotoğraf her yerde güncellenir.
 */
class ProfilePhotoViewModel(private val profile: ProfileRepository, private val session: SessionManager) : ViewModel() {
    data class UiState(val busy: Boolean = false, val message: String? = null, val done: Boolean = false)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun upload(file: PickedFile) {
        val problem = problemWith(file)
        if (problem != null) {
            _state.update { it.copy(message = problem) }
            return
        }
        run(AppText.v2peopleFotografGuncellendi()) { profile.uploadPhoto(file) }
    }

    fun remove() = run(AppText.v2peopleFotografKaldirildi()) { profile.deletePhoto() }

    private fun run(success: String, block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null, done = false) }
        viewModelScope.launch {
            attempt { block(); session.refresh() }
                .onSuccess { _state.update { it.copy(busy = false, message = success, done = true) } }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    fun showMessage(text: String) = _state.update { it.copy(message = text) }
    fun messageShown() = _state.update { it.copy(message = null, done = false) }

    companion object {
        /** Sunucunun kabul ettiği görsel türü ve boyutu (bkz. [ImageRules]); uygun değilse kullanıcıya gösterilecek metin. */
        fun problemWith(file: PickedFile): String? = when {
            file.contentType !in ImageRules.contentTypes -> AppText.v2peopleYalnizcaFotograf()
            file.bytes.size > ImageRules.MAX_BYTES -> AppText.v2peopleFotografCokBuyuk((ImageRules.MAX_BYTES / 1024 / 1024).toString())
            else -> null
        }
    }
}

/** Menü başlığındaki dokunulabilir yüz: köşesinde küçük kalem; dokununca fotoğraf alt sayfası açılır. */
@Composable
fun ProfileAvatarButton(access: Access, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    val me = access.me.user
    Box(Modifier.pressScale(0.94f, onClick)) {
        Avatar(me.displayName, me.photoUrl, size = 52)
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 4.dp, y = 4.dp)
                .size(22.dp)
                .background(t.surface, CircleShape)
                .border(1.5.dp, t.line, CircleShape),
            contentAlignment = Alignment.Center,
        ) { KIcon(KI.Edit, size = 13.dp, tint = LocalBrand.current.ink) }
    }
}

/** Fotoğraf seç / kaldır alt sayfası. Mesajlar [onMessage] ile sayfanın kendi bildirimine gider. */
@Composable
fun ProfilePhotoSheet(container: AppContainer, access: Access, visible: Boolean, onDismiss: () -> Unit, onMessage: (String) -> Unit) {
    val vm = viewModel { ProfilePhotoViewModel(container.profileRepository, container.session) }
    val state by vm.state.collectAsStateWithLifecycle()
    val picker = rememberMediaPicker(onPicked = { it.firstOrNull()?.let(vm::upload) }, onError = vm::showMessage)
    LaunchedEffect(state.message) {
        state.message?.let {
            onMessage(it)
            if (state.done) onDismiss()
            vm.messageShown()
        }
    }
    val me = access.me.user
    KSheet(visible = visible, onDismiss = onDismiss, title = AppText.v2peopleProfilFotografi()) {
        Box(Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally)) {
            Avatar(me.displayName, me.photoUrl, size = 112)
        }
        Note(AppText.v2peopleFotografNotu(), center = true)
        KButton(AppText.v2peopleFotografSec(), { picker.launch() }, icon = KI.Gal, fill = true, loading = state.busy, enabled = !state.busy)
        if (me.photoUrl != null) {
            KButton(AppText.v2peopleFotografiKaldir(), vm::remove, kind = ButtonKind.Neutral, icon = KI.Trash, fill = true, enabled = !state.busy)
        }
        KButton(AppText.commonVazgec(), onDismiss, kind = ButtonKind.Text, fill = true)
    }
}
