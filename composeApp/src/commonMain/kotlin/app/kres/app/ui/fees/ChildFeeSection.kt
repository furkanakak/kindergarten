package app.kres.app.ui.fees

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.kres.app.AppContainer
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KLink
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.KeyValues
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Section
import app.kres.app.ui.main.ChildFeesRoute
import app.kres.shared.i18n.AppText
import app.kres.shared.model.ChildFeeDto
import kotlinx.coroutines.launch

/*
 * Personelin kişi ekranlarındaki aidat parçaları (aidat izniyle; sunucu özeti yalnızca ona gönderir):
 * çocuk ayrıntısında aylık tutar, ödeme günü, ödenmemiş ay ve toplam borç; veli ayrıntısında çocuk başına özet.
 * İkisi de çocuğun aidat geçmişine bağlanır.
 */

/** "2 ay ödenmedi · ₺29.000,00" ya da "Borcu yok". */
fun ChildFeeDto.debtSummary(): String =
    if (outstandingKurus == 0L && unpaidMonths == 0) AppText.feesBorcuYok() else AppText.feesBorcOzeti(unpaidMonths, Format.money(outstandingKurus))

/** Çocuk ayrıntısındaki "Aidat" bölümü; [canEdit] ise aylık tutar ve ödeme günü buradan değiştirilir. */
@Composable
fun ChildFeeSection(container: AppContainer, participantId: String, name: String, fee: ChildFeeDto, canEdit: Boolean, onChanged: () -> Unit) {
    var editing by remember { mutableStateOf(false) }
    Section(AppText.commonAidat()) {
        Card {
            KeyValues(
                buildList {
                    val amount = fee.monthlyFeeKurus
                    val day = fee.dueDay
                    if (amount != null && day != null) {
                        add(AppText.feesAylikAidat() to Format.money(amount))
                        add(AppText.feesOdemeGunu() to AppText.feesHerAyinGunu(day))
                    } else {
                        add(AppText.feesAylikAidat() to AppText.feesAidatGirilmemis())
                    }
                    add(AppText.feesOdenmemisAy() to fee.unpaidMonths.toString())
                    add(AppText.feesToplamBorc() to Format.money(fee.outstandingKurus))
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KButton(
                    AppText.feesAidatGecmisi(), { container.navigator.open(ChildFeesRoute(participantId, name)) },
                    kind = ButtonKind.Secondary, icon = KI.Fee, small = true,
                )
                if (canEdit) KButton(AppText.feesAidatiDuzenle(), { editing = true }, kind = ButtonKind.Neutral, icon = KI.Edit, small = true)
            }
        }
    }
    if (canEdit) {
        FeePlanSheet(container, participantId, fee, visible = editing, onDismiss = { editing = false }, onSaved = { editing = false; onChanged() })
    }
}

/** Veli ayrıntısında çocuğun altındaki satır: borç özeti ve aidat geçmişi bağlantısı. */
@Composable
fun GuardianChildFeeLine(container: AppContainer, participantId: String, name: String, fee: ChildFeeDto) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Note(fee.debtSummary(), Modifier.weight(1f))
        KLink(AppText.feesAidatGecmisi(), { container.navigator.open(ChildFeesRoute(participantId, name)) })
    }
}

@Composable
private fun FeePlanSheet(container: AppContainer, participantId: String, fee: ChildFeeDto, visible: Boolean, onDismiss: () -> Unit, onSaved: () -> Unit) {
    KSheet(visible = visible, onDismiss = onDismiss, title = AppText.feesAidatiDuzenle()) {
        val scope = rememberCoroutineScope()
        var amount by remember(fee) { mutableStateOf(fee.monthlyFeeKurus?.let { Format.money(it).removePrefix("₺") } ?: "") }
        var day by remember(fee) { mutableStateOf(fee.dueDay?.toString() ?: "") }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        val kurus = Format.parseMoney(amount)
        val dueDay = day.trim().toIntOrNull()?.takeIf { it in 1..31 }

        KField(
            amount, { amount = it }, label = AppText.feesTutarOr1250000(), icon = KI.Fee,
            error = if (amount.isNotBlank() && kurus == null) AppText.designGecersizDeger() else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        KField(
            day, { day = it.filter(Char::isDigit).take(2) }, label = AppText.feesOdemeGunu(), icon = KI.Cal,
            error = if (day.isNotBlank() && dueDay == null) AppText.feesGecersizGun() else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Note(AppText.feesOdemeGunuAciklama())
        error?.let { Note(it) }
        KButton(
            AppText.commonKaydet(),
            onClick = {
                busy = true
                scope.launch {
                    attempt { container.feesRepository.savePlan(participantId, kurus!!, dueDay!!) }
                        .onSuccess { busy = false; onSaved() }
                        .onFailure { e -> busy = false; error = e.userMessage() }
                }
            },
            fill = true, icon = KI.Check, loading = busy,
            enabled = kurus != null && kurus > 0 && dueDay != null,
        )
        KButton(AppText.commonVazgec(), onClick = onDismiss, kind = ButtonKind.Text, fill = true)
    }
}
