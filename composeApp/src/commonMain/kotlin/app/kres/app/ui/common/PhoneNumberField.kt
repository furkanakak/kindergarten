package app.kres.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.pressScale
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText
import app.kres.shared.model.PhoneNumbers
import app.kres.shared.model.PhoneNumbers.Country

/**
 * Telefon numarası girişi: solda bayraklı ülke kodu (dokununca aramalı ülke listesi alttan açılır), sağda ulusal
 * numara. Numara yalnızca hane olarak tutulur ([digits]); ekranda ülkenin gruplamasıyla boşluklu görünür. Hata
 * numaranın hemen altında yazar: yazılan numara geçersizse, alan yarım bırakılınca ya da çağıran [showError] dediğinde
 * (ör. gönderirken).
 * Yer tutucuda belirli bir ülkenin örneği yoktur.
 */
@Composable
fun PhoneNumberField(
    country: Country,
    onCountryChange: (Country) -> Unit,
    digits: String,
    onDigitsChange: (String) -> Unit,
    locale: String,
    modifier: Modifier = Modifier,
    label: String = AppText.v2peopleTelefonNumarasi(),
    showError: Boolean = false,
) {
    var picking by remember { mutableStateOf(false) }
    // Alan bir kez odaklanıp bırakıldıysa yarım numara da hata sayılır; yazarken erkenden uyarmayız.
    var focused by remember { mutableStateOf(false) }
    var left by remember { mutableStateOf(false) }
    val valid = PhoneNumbers.isValid(country, digits)
    val complain = digits.isNotEmpty() && (showError || (left && !focused) || digits.length >= country.minDigits)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        CountryButton(country, onClick = { picking = true })
        KField(
            value = digits,
            onValueChange = { onDigitsChange(PhoneNumbers.nationalDigits(country, it).take(country.maxDigits)) },
            label = label,
            icon = KI.Phone,
            error = if (complain && !valid) AppText.v2peopleGecerliTelefon() else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            visualTransformation = remember(country) { PhoneVisualTransformation(country) },
            modifier = Modifier.weight(1f).onFocusChanged {
                if (focused && !it.hasFocus) left = true
                focused = it.hasFocus
            },
        )
    }
    CountryPicker(
        visible = picking,
        selected = country,
        locale = locale,
        onDismiss = { picking = false },
        onSelect = {
            picking = false
            onCountryChange(it)
        },
    )
}

/** Ülke düğmesi: alanla aynı yükseklikte bayrak ve "+90". */
@Composable
private fun CountryButton(country: Country, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    val label = AppText.v2peopleUlkeKodu()
    Row(
        Modifier
            .height(56.dp)
            .clip(RoundedCornerShape(KresDims.field))
            .background(t.surface2)
            .pressScale(0.96f, onClick)
            .semantics { contentDescription = "$label: ${country.nameEn} +${country.dial}" }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(country.flag, fontSize = 20.sp)
        Text("+${country.dial}", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = t.ink)
        KIcon(KI.Chev, size = 14.dp, tint = t.muted)
    }
}

/** Aramalı ülke listesi (ad, ISO kodu ya da ülke koduyla). */
@Composable
fun CountryPicker(visible: Boolean, selected: Country, locale: String, onDismiss: () -> Unit, onSelect: (Country) -> Unit) {
    var query by remember { mutableStateOf("") }
    KSheet(visible = visible, onDismiss = { query = ""; onDismiss() }, title = AppText.v2peopleUlkeKodu()) {
        KField(query, { query = it }, label = AppText.v2peopleUlkeAra(), icon = KI.Search)
        val matches = filterCountries(query, locale)
        if (matches.isEmpty()) Note(AppText.v2peopleSonucYok())
        matches.forEach { c ->
            CountryRow(c, locale, c.iso == selected.iso) {
                query = ""
                onSelect(c)
            }
        }
    }
}

@Composable
private fun CountryRow(country: Country, locale: String, selected: Boolean, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KresDims.tile))
            .background(if (selected) t.surface2 else t.surface)
            .pressScale(0.98f, onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(country.flag, fontSize = 22.sp)
        Text(country.name(locale), style = MaterialTheme.typography.bodyLarge, color = t.ink, modifier = Modifier.weight(1f))
        Text("+${country.dial}", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = t.muted)
        if (selected) Box { KIcon(KI.Check, size = 18.dp) }
    }
}

/** Ülke araması: ad (iki dilde), ISO kodu ya da ülke kodu. */
fun filterCountries(query: String, locale: String): List<Country> {
    val q = query.trim().lowercase().removePrefix("+")
    val all = PhoneNumbers.countries.sortedBy { it.name(locale).lowercase() }
    if (q.isEmpty()) return all
    return all.filter {
        it.nameTr.lowercase().contains(q) || it.nameEn.lowercase().contains(q) || it.iso.lowercase() == q || it.dial.startsWith(q)
    }
}

/** Haneleri ülkenin gruplamasıyla gösterir; imleç boşlukların üzerinden atlar. */
private class PhoneVisualTransformation(private val country: Country) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val formatted = PhoneNumbers.format(country, raw)
        // Biçimli metindeki her hanenin yeri.
        val digitPositions = formatted.indices.filter { formatted[it].isDigit() }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = when {
                offset <= 0 -> 0
                offset >= digitPositions.size -> formatted.length
                else -> digitPositions[offset - 1] + 1
            }

            override fun transformedToOriginal(offset: Int): Int = digitPositions.count { it < offset }.coerceAtMost(raw.length)
        }
        return TransformedText(AnnotatedString(formatted), mapping)
    }
}
