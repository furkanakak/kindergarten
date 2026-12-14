package app.kres.app.ui.main

import androidx.compose.animation.core.tween
import app.kres.app.ui.design.KresEase
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kres.app.session.Access
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.theme.parseHexColor
import app.kres.shared.i18n.AppText
import app.kres.shared.model.ContextDto
import app.kres.shared.model.Role
import coil3.compose.AsyncImage

/** Seçicideki bir giriş: bir bağlamın bir çocuğu ya da (personel bağlamında) kurumun kendisi. */
data class PickerEntry(
    val membershipId: String,
    val childId: String?,
    val label: String,
    val photoUrl: String?,
    /** Bu girişin kurumu, şu an açık olandan farklıysa logosu ve rengi rozet olarak görünür. */
    val organizationName: String,
    val organizationLogo: String?,
    val organizationColor: String,
    val otherOrganization: Boolean,
    val selected: Boolean,
)

/**
 * Seçicinin girişleri. Veli bağlamında her çocuk ayrı giriştir; personel bağlamı kurum logosu ve rol adıyla tek
 * giriştir. Sıra: önce açık bağlamın çocukları, sonra öbür kurumlar (kurum adına göre).
 */
fun pickerEntries(access: Access): List<PickerEntry> {
    val currentMembership = access.me.user.id
    val currentOrg = access.me.organization.id
    fun entriesOf(ctx: ContextDto): List<PickerEntry> {
        val other = ctx.organization.id != currentOrg
        val base = { childId: String?, label: String, photo: String? ->
            PickerEntry(
                membershipId = ctx.membershipId,
                childId = childId,
                label = label,
                photoUrl = photo,
                organizationName = ctx.organization.name,
                organizationLogo = ctx.organization.logoUrl,
                organizationColor = ctx.organization.primaryColor,
                otherOrganization = other,
                selected = ctx.membershipId == currentMembership &&
                    (childId == null || childId == access.selectedChild?.id),
            )
        }
        return if (ctx.role == Role.GUARDIAN) ctx.children.map { base(it.id, it.firstName, it.photoUrl) }
        else listOf(base(null, ctx.role.title, ctx.organization.logoUrl))
    }
    val (current, others) = access.contexts.partition { it.membershipId == currentMembership }
    return current.flatMap(::entriesOf) + others.sortedBy { it.organization.name }.flatMap(::entriesOf)
}

/**
 * Büyük başlığın üstündeki yuvarlak çocuk fotoğrafları. Seçili olan ana renkte halkalıdır ve hafifçe büyür;
 * başka kurumdaki çocuğun fotoğrafında o kurumun küçük logosu (ya da renginde baş harfi) rozet olarak durur.
 * Aynı kurumdaki kardeşe dokunmak yalnız seçili çocuğu değiştirir; başka kurumdakine dokunmak kurumu, temayı ve
 * veriyi değiştirir.
 */
@Composable
fun ContextPicker(access: Access, switching: Boolean, onSelect: (PickerEntry) -> Unit, modifier: Modifier = Modifier) {
    val entries = pickerEntries(access)
    Row(
        modifier
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 2.dp)
            .semantics { contentDescription = AppText.contextCocukSec() },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        entries.forEach { entry ->
            val scale by animateFloatAsState(if (entry.selected) 1.08f else 1f, tween(500, easing = KresEase))
            val brand = LocalBrand.current
            val tokens = LocalSekerBulut.current
            Column(
                Modifier
                    .widthIn(max = 72.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(enabled = !switching && !entry.selected) { onSelect(entry) }
                    .semantics { selected = entry.selected }
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.scale(scale)) {
                    val ring = if (entry.selected) brand.brand else tokens.surface.copy(alpha = 0.7f)
                    Box(Modifier.border(3.dp, ring, CircleShape).padding(3.dp)) {
                        Avatar(entry.label, entry.photoUrl, size = 52)
                    }
                    if (entry.otherOrganization) {
                        OrganizationBadge(entry, Modifier.align(Alignment.BottomEnd))
                    }
                }
                Text(
                    entry.label,
                    style = KresType.quickLabel,
                    color = if (entry.selected) brand.ink else tokens.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun OrganizationBadge(entry: PickerEntry, modifier: Modifier = Modifier) {
    val color = parseHexColor(entry.organizationColor) ?: MaterialTheme.colorScheme.secondary
    Box(
        modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.5.dp, color, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (entry.organizationLogo != null) {
            AsyncImage(model = entry.organizationLogo, contentDescription = entry.organizationName, modifier = Modifier.size(16.dp).clip(CircleShape))
        } else {
            Text(entry.organizationName.take(1).uppercase(), style = MaterialTheme.typography.labelSmall, color = color)
        }
    }
}
