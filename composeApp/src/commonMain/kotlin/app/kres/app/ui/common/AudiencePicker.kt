package app.kres.app.ui.common

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import app.kres.app.session.Access

/**
 * Duyuru, etkinlik ve anketin kime gideceği: "Tüm kurum" ya da bir sınıf.
 * "Tüm kurum" yalnızca ORG_BROADCAST izni olanlara görünür; öğretmen yalnızca kendi sınıflarını seçebilir.
 * [groupId] null ise tüm kurum demektir.
 */
@Composable
fun AudiencePicker(access: Access, groupId: String?, onChange: (String?) -> Unit) {
    Column {
        Text(AppText.commonKime(), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (access.canBroadcastToOrganization) {
                FilterChip(selected = groupId == null, onClick = { onChange(null) }, label = { Text(AppText.commonTumKurum()) })
            }
            access.groups.forEach { group ->
                FilterChip(selected = groupId == group.id, onClick = { onChange(group.id) }, label = { Text(group.name) })
            }
        }
    }
}

/** Formların başlangıç hedefi: izin varsa tüm kurum, yoksa ilk sınıf. */
fun Access.defaultAudience(): String? = if (canBroadcastToOrganization) null else groups.firstOrNull()?.id
