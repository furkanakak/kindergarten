package app.kres.app.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kres.app.ui.common.Format
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime

/**
 * Tarih alanı: tek bir alan, dokununca alttan takvim açılır (gün/ay/yıl kutuları yok). [date] boşsa yalnızca etiket
 * görünür. [min]/[max] seçilebilecek aralığı sınırlar. [onClear] verilirse (isteğe bağlı tarih) seçicide "Temizle" de
 * çıkar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KDateField(
    date: LocalDate?,
    onChange: (LocalDate) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    min: LocalDate? = null,
    max: LocalDate? = null,
    error: String? = null,
    enabled: Boolean = true,
    onClear: (() -> Unit)? = null,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    KField(
        value = date?.let { Format.date(it) } ?: "",
        onValueChange = {},
        label = label,
        icon = KI.Cal,
        error = error,
        readOnly = true,
        enabled = enabled,
        onClick = if (enabled) ({ open = true }) else null,
        modifier = modifier,
    )
    KSheet(open, { open = false }, title = label) {
        val minMs = min?.utcMillis()
        val maxMs = max?.utcMillis()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date?.utcMillis(),
            initialDisplayedMonthMillis = (date ?: min)?.utcMillis(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    (minMs == null || utcTimeMillis >= minMs) && (maxMs == null || utcTimeMillis <= maxMs)
            },
        )
        val t = LocalSekerBulut.current
        val b = LocalBrand.current
        DatePicker(
            state = state,
            title = null,
            headline = null,
            showModeToggle = false,
            colors = DatePickerDefaults.colors(
                containerColor = t.surface,
                selectedDayContainerColor = b.brand,
                selectedDayContentColor = b.onBrand,
                todayDateBorderColor = b.brand,
                todayContentColor = b.ink,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onClear != null) {
                KButton(AppText.designTemizle(), { onClear(); open = false }, Modifier.weight(1f), kind = ButtonKind.Neutral, fill = true)
            }
            KButton(
                AppText.designTamam(),
                onClick = {
                    state.selectedDateMillis?.let { onChange(it.utcDate()) }
                    open = false
                },
                modifier = Modifier.weight(1f),
                enabled = state.selectedDateMillis != null,
                fill = true,
            )
        }
    }
}

/**
 * Saat alanı: tek bir alan, dokununca alttan saat seçici açılır (24 saat). [optional] ise seçiciden "Temizle" ile
 * boşaltılabilir.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KTimeField(
    time: LocalTime?,
    onChange: (LocalTime?) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    optional: Boolean = false,
    error: String? = null,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    KField(
        value = time?.let { "${it.hour.toString().padStart(2, '0')}:${it.minute.toString().padStart(2, '0')}" } ?: "",
        onValueChange = {},
        label = label,
        icon = KI.Clock,
        error = error,
        readOnly = true,
        onClick = { open = true },
        modifier = modifier,
    )
    KSheet(open, { open = false }, title = label) {
        val state = rememberTimePickerState(initialHour = time?.hour ?: 10, initialMinute = time?.minute ?: 0, is24Hour = true)
        val t = LocalSekerBulut.current
        val b = LocalBrand.current
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TimePicker(
                state = state,
                colors = TimePickerDefaults.colors(
                    clockDialColor = t.surface2,
                    selectorColor = b.brand,
                    timeSelectorSelectedContainerColor = b.soft,
                    timeSelectorSelectedContentColor = b.ink,
                    timeSelectorUnselectedContainerColor = t.surface2,
                    timeSelectorUnselectedContentColor = t.ink,
                ),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (optional) {
                KButton(AppText.designTemizle(), { onChange(null); open = false }, Modifier.weight(1f), kind = ButtonKind.Neutral, fill = true)
            }
            KButton(
                AppText.designTamam(),
                { onChange(LocalTime(state.hour, state.minute)); open = false },
                Modifier.weight(1f),
                fill = true,
            )
        }
    }
}

private fun LocalDate.utcMillis(): Long = atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()

private fun Long.utcDate(): LocalDate = Instant.fromEpochMilliseconds(this).toLocalDateTime(TimeZone.UTC).date
