package app.kres.app.ui.common

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kres.app.session.Access
import app.kres.app.ui.design.FieldLabel
import app.kres.app.ui.design.KChip

/**
 * Duyuru, etkinlik ve anketin kime gideceği: "Tüm kurum" ya da bir sınıf.
 * "Tüm kurum" yalnızca ORG_BROADCAST izni olanlara görünür; öğretmen yalnızca kendi sınıflarını seçebilir.
 * [groupId] null ise tüm kurum demektir. Görünüm: etiket (`.lbl`) ve altında sarılan tekli seçim çipleri.
 */
@Composable
fun AudiencePicker(access: Access, groupId: String?, onChange: (String?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FieldLabel(AppText.commonKime())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (access.canBroadcastToOrganization) {
                KChip(AppText.commonTumKurum(), selected = groupId == null, onClick = { onChange(null) }, role = Role.RadioButton)
            }
            access.groups.forEach { group ->
                KChip(group.name, selected = groupId == group.id, onClick = { onChange(group.id) }, role = Role.RadioButton)
            }
        }
    }
}

/** Formların başlangıç hedefi: izin varsa tüm kurum, yoksa ilk sınıf. */
fun Access.defaultAudience(): String? = if (canBroadcastToOrganization) null else groups.firstOrNull()?.id
