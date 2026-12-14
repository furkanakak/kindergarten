package app.kres.app.ui.design.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.CloudPath
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.PathStep
import app.kres.app.ui.theme.KresTheme
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.model.BrandPalettes
import kotlinx.coroutines.delay

/*
 * Geliştirici galerisi: hareket parçalarını tek pencerede denemek için. Uygulamanın gezinmesinden ulaşılamaz;
 * IDE'den bu dosyadaki `main` çalıştırılır. Yazılar geliştirici içindir (çeviri gerekmez).
 */

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "Hareket galerisi", state = rememberWindowState(width = 460.dp, height = 900.dp)) {
        KresTheme(BrandPalettes.default.palette) { MotionGallery() }
    }
}

@Composable
fun MotionGallery() {
    var reduce by remember { mutableStateOf(false) }
    val t = LocalSekerBulut.current
    CompositionLocalProvider(LocalReduceMotion provides reduce, LocalContentColor provides t.ink) {
        LazyColumn(
            Modifier.fillMaxSize().background(t.bg).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item { KButton(if (reduce) "Hareketi azalt: açık" else "Hareketi azalt: kapalı", onClick = { reduce = !reduce }, kind = ButtonKind.Neutral) }
            item { AttendanceDemo() }
            item { MedicationDemo() }
            item { PickupDemo() }
            item { ReportDemo() }
            item { BarsDemo() }
            item { FeedDemo() }
            item { Text("8. Boş durum"); DriftingCloud() }
        }
    }
}

@Composable
private fun AttendanceDemo() {
    var present by remember { mutableIntStateOf(10) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("1. Yoklama")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CountUpText(present, 13, Modifier.bounceOnce(present == 13)) { n, all -> "$n/$all geldi" }
            CloudHop(present == 13)
            TickPop(present > 10)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KButton("Geldi", onClick = { if (present < 13) present++ })
            KButton("Sıfırla", onClick = { present = 10 }, kind = ButtonKind.Neutral)
        }
    }
}

private data class DemoMed(val id: Int, val name: String, val done: Boolean = false)

@Composable
private fun MedicationDemo() {
    val meds = remember { mutableStateListOf(DemoMed(1, "Ali · şurup"), DemoMed(2, "Ece · damla"), DemoMed(3, "Can · krem")) }
    Column {
        Text("2. İlaç")
        LazyColumn(Modifier.fillMaxWidth().height(170.dp)) {
            items(meds.pendingFirst { it.done }, key = { it.id }) { m ->
                Row(
                    motionItem().fillMaxWidth().doneStripe(m.done).padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(m.name, Modifier.weight(1f))
                    MorphTickButton("Verildi", m.done, onClick = {
                        val i = meds.indexOfFirst { it.id == m.id }
                        meds[i] = m.copy(done = true)
                    })
                }
            }
        }
    }
}

@Composable
private fun PickupDemo() {
    var home by remember { mutableStateOf(false) }
    val steps = listOf(
        PathStep("08:42", "Geldi", color = t().ok, icon = KI.Att),
        PathStep("12:10", "Öğle yemeği", color = t().c2, icon = KI.Meal),
        PathStep("16:30", "Teslim edildi", color = t().c4, icon = KI.Home),
    )
    Column {
        Text("3. Teslim")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Ali Yılmaz")
            HomeBadge(home)
            KButton(if (home) "Geri al" else "Teslim et", onClick = { home = !home }, kind = ButtonKind.Secondary)
        }
        CloudPath(steps, nowIndex = if (home) 2 else 1, animateFill = true)
    }
}

@Composable
private fun t() = LocalSekerBulut.current

@Composable
private fun ReportDemo() {
    var round by remember { mutableIntStateOf(0) }
    Column {
        Text("4. Günlük rapor")
        KButton("Yeniden oynat", onClick = { round++ }, kind = ButtonKind.Neutral)
        androidx.compose.runtime.key(round) {
            listOf("Uyku: 1 sa 20 dk", "Ruh hâli: neşeli", "Yemek: hepsini yedi").forEachIndexed { i, s ->
                Row(Modifier.staggerIn(i).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(s, Modifier.weight(1f))
                    if (i == 2) FullPlate(full = true)
                }
            }
        }
    }
}

@Composable
private fun BarsDemo() {
    var paid by remember { mutableStateOf(false) }
    var voted by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("5. Aidat")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TickPop(paid, size = 22.dp)
            Text(if (paid) "Ödendi" else "Bekliyor")
            KButton("Öde", onClick = { paid = !paid }, kind = ButtonKind.Secondary)
        }
        MotionProgress(if (paid) 1f else 0.6f)
        Text("6. Anket")
        listOf(0.62f, 0.25f, 0.13f).forEachIndexed { i, f -> GrowBar(f, revealed = voted, delayMillis = staggerDelay(i)) }
        KButton(if (voted) "Oyu geri al" else "Oy ver", onClick = { voted = !voted }, kind = ButtonKind.Neutral)
    }
}

@Composable
private fun FeedDemo() {
    val items = remember { mutableStateListOf(1) }
    var next by remember { mutableIntStateOf(2) }
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(refreshing) { if (refreshing) { delay(1200); items.add(0, next++); refreshing = false } }
    Column {
        Text("7. Yeni duyuru · 9. Çekip yenile (fareyle aşağı sürükleyin)")
        CloudRefreshBox(refreshing, onRefresh = { refreshing = true }, Modifier.fillMaxWidth().height(220.dp)) {
            LazyColumn(Modifier.fillMaxSize()) {
                items(items, key = { it }) { id ->
                    Row(
                        motionItem().springInFromTop(isNew = id != 1).fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PulseDot(pulse = id != 1)
                        Text("Duyuru #$id")
                    }
                }
            }
        }
        Box(Modifier.padding(top = 6.dp)) { KButton("Yeni duyuru ekle", onClick = { items.add(0, next++) }, kind = ButtonKind.Neutral) }
    }
}
