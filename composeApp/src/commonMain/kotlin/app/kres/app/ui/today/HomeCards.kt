package app.kres.app.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.design.motion.CloudHop
import app.kres.app.ui.design.motion.CountUpText
import app.kres.app.ui.design.motion.HomeBadge
import app.kres.app.ui.design.motion.bounceOnce
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix

/**
 * Ana sayfanın konu kartı: ikon, konu adı, bugünkü durum ve kısa alt satır. Dokununca konunun KENDİ sayfası açılır
 * (bir kart, bir konu). [route] kabuğa verilen hedeftir (sekme ya da sayfa).
 */
data class HomeCard(
    val icon: KI,
    val label: String,
    val value: String,
    val sub: String?,
    val route: Any,
    /** Verilirse değer satırı bu sayaçla sayarak artar (ör. "12/13 geldi"); [value] ekran okuyucu metnidir. */
    val count: CardCount? = null,
    /** Konu bugün tamamlandı (herkes geldi): kart bir kez seker, köşede bulut belirir. */
    val complete: Boolean = false,
    /** Teslim kartı: en az bir çocuk evde ise küçük ev rozeti. */
    val home: Boolean = false,
)

/** Kart sayacı: [value] / [total] ve yazısı. */
class CardCount(val value: Int, val total: Int, val text: (Int, Int) -> String)

/** Kartlar ikişerli satırlarda; tek kalan kart satırın yarısını kaplar. */
@Composable
fun HomeCardGrid(cards: List<HomeCard>, onOpen: (Any) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cards.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { c -> HomeCardView(c, Modifier.weight(1f)) { onOpen(c.route) } }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HomeCardView(card: HomeCard, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    Card(modifier.bounceOnce(card.complete), padding = PaddingValues(14.dp), spacing = 8.dp, onClick = onClick) {
        // Üst satır: ikon solda, rozetler (tamamlandı bulutu, ev) sağda. Konu adı ikonun ALTINDA, kartın tüm
        // genişliğinde ve en çok iki satır: dar kartta da rozet yüzünden kesilmez ("Att…", "…" olmaz).
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.size(36.dp).background(mix(moduleColor(card.icon), 0.16f, t.surface), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) { KIcon(card.icon, size = 22.dp) }
            Box(Modifier.weight(1f))
            CloudHop(card.complete, size = 30.dp)
            HomeBadge(card.home, size = 26.dp)
        }
        Text(card.label, style = KresType.tileSub, color = t.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val count = card.count
        if (count != null) {
            CountUpText(count.value, count.total, style = MaterialTheme.typography.titleSmall, color = t.ink, maxLines = 2, format = count.text)
        } else {
            Text(card.value, style = MaterialTheme.typography.titleSmall, color = t.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        card.sub?.let { Text(it, style = KresType.tileSub, color = t.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}
