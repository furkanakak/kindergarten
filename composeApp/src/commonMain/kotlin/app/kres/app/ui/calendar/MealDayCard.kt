package app.kres.app.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix
import app.kres.shared.i18n.AppText
import app.kres.shared.model.MenuDayDto

/** Bir öğün: küçük ikonu, adı ve yemekleri. */
private data class Meal(val icon: KI, val label: String, val food: String)

private fun meals(menu: MenuDayDto) = listOf(
    Meal(KI.Star, AppText.commonKahvalti2(), menu.breakfast),
    Meal(KI.Meal, AppText.commonOgle2(), menu.lunch),
    Meal(KI.Tmpl, AppText.commonIkindi2(), menu.snack),
)

/**
 * Günün öğünleri (tek kartın içi): her öğün kendi yumuşak köşeli bölmesinde, öğün renginin çok açık tonunda;
 * solda küçük öğün ikonu, üstte küçük kalın soluk öğün adı, altında mürekkep renginde yemekler.
 * Ana sayfadaki menü kartı ve yemek listesi ekranı aynı görünümü kullanır.
 */
@Composable
fun MealSections(menu: MenuDayDto, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        meals(menu).filter { it.food.isNotBlank() }.forEach { MealSection(it) }
    }
}

@Composable
private fun MealSection(meal: Meal) {
    val t = LocalSekerBulut.current
    val color = moduleColor(meal.icon)
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .background(mix(color, if (t.dark) 0.14f else 0.09f, t.surface), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(38.dp).background(t.surface, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
            KIcon(meal.icon, size = 22.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                meal.label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = t.muted,
            )
            Text(meal.food, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = t.ink)
        }
    }
}
