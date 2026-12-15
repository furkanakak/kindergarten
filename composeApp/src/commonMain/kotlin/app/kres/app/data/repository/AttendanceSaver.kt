package app.kres.app.data.repository

import app.kres.app.data.network.ApiException
import app.kres.app.data.storage.CacheStore
import app.kres.app.ui.common.userMessage
import app.kres.shared.i18n.AppText
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.AttendanceMark
import app.kres.shared.model.AttendanceStatus
import app.kres.shared.model.AttendanceSyncOp
import app.kres.shared.model.DayLock
import app.kres.shared.model.SyncOpStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.random.Random

/** Bir çocuğun bir gündeki yoklama işareti. */
data class MarkKey(val groupId: String, val date: LocalDate, val participantId: String)

/** Satırın kayıt durumu (satırda küçük gösterge). */
sealed interface MarkState {
    data object Saving : MarkState
    data object Saved : MarkState

    /** Bağlantı yok: cihazda bekliyor, bağlantı gelince gönderilecek. */
    data object Queued : MarkState

    /** Kaydedilemedi. [retryable] `false` ise (ör. gün kilitlendi) yeniden denemek anlamsızdır. */
    data class Failed(val message: String, val retryable: Boolean) : MarkState
}

/** Satırda gösterilecek seçim: son dokunulan durum ve kaydın hâli; kaydedilince sunucunun satırı [entry]. */
data class RowMark(val status: AttendanceStatus, val state: MarkState, val entry: AttendanceEntryDto? = null)

/**
 * Yoklamanın anında kaydı. Her dokunuş hemen gönderilir; aynı çocuk için istekler sırayla gider (çocuk başına tek
 * şerit): biri yoldayken gelen yeni dokunuşlar birleşir ve yalnızca en sonuncusu, öncekinin yanıtı gelince gönderilir.
 * Böylece eski bir istek yenisinden sonra sunucuya ulaşıp onu ezemez; son seçim kazanır.
 *
 * Bağlantı yoksa işaret cihazda kuyruğa alınır ([CacheStore]'da saklanır, uygulama kapansa da kalır) ve bağlantı
 * gelince çevrimdışı eşitleme ucuyla (opId ile tekrar güvenli, dokunuş anıyla) gönderilir. Sunucu reddederse
 * (ör. gece yarısı geçti: geçmiş gün kilidi) işaret kuyruktan düşer, satırda hata ve bir bildirim görünür; yeniden
 * denenmez.
 *
 * Uygulama boyunca tektir (AppContainer); ekrandan çıkınca yoldaki kayıt yarıda kalmaz.
 */
class AttendanceSaver(
    private val repo: ClassroomRepository,
    private val store: CacheStore,
    private val scope: CoroutineScope,
    private val now: () -> Instant = { Clock.System.now() },
    flushEveryMillis: Long = FLUSH_EVERY_MILLIS,
) {
    private val _marks = MutableStateFlow<Map<MarkKey, RowMark>>(emptyMap())
    val marks: StateFlow<Map<MarkKey, RowMark>> = _marks.asStateFlow()

    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 16)

    /** Kullanıcıya gösterilecek kısa bildirimler (ör. kuyruktaki işaret reddedildi). */
    val notices: SharedFlow<String> = _notices.asSharedFlow()

    private val _reload = MutableSharedFlow<MarkKey>(extraBufferCapacity = 16)

    /** Sunucuda daha yeni kayıt çıktı: ekran o günü yeniden yüklemeli. */
    val reload: SharedFlow<MarkKey> = _reload.asSharedFlow()

    private data class Pending(val status: AttendanceStatus, val recordedAt: Instant, val opId: String, val viaSync: Boolean)

    private class Lane {
        var desired: Pending? = null
        var running = false
    }

    private val lock = Mutex()
    private val lanes = mutableMapOf<MarkKey, Lane>()
    private val queued = linkedMapOf<MarkKey, Pending>()
    private val json = Json { ignoreUnknownKeys = true }

    init {
        load()
        if (flushEveryMillis > 0) {
            scope.launch {
                while (true) {
                    delay(flushEveryMillis)
                    flush()
                }
            }
        }
    }

    /** Dokunuş: [status] hemen kaydedilir (yoldaki istek bitince, sırayla). */
    fun submit(key: MarkKey, status: AttendanceStatus) {
        scope.launch {
            lock.withLock {
                val lane = lanes.getOrPut(key) { Lane() }
                if (queued.remove(key) != null) persist() // yeni seçim kuyruktaki eskisinin yerini alır
                lane.desired = Pending(status, now(), newOpId(), viaSync = false)
                setRow(key, RowMark(status, MarkState.Saving))
                startIfIdle(key, lane)
            }
        }
    }

    /** Hatalı satırı yeniden dener. */
    fun retry(key: MarkKey) {
        val row = _marks.value[key] ?: return
        submit(key, row.status)
    }

    /** Kuyruktaki işaretleri göndermeyi dener (bağlantı geldi ya da düzenli aralıkla). */
    fun flush() {
        scope.launch {
            lock.withLock {
                queued.keys.toList().forEach { key ->
                    val lane = lanes.getOrPut(key) { Lane() }
                    if (lane.running || lane.desired != null) return@forEach
                    lane.desired = queued.remove(key)
                    startIfIdle(key, lane)
                }
                persist()
            }
        }
    }

    /** Ekran yeni yüklenen günü gösterir: bu güne ait kaydedilmiş satırlar sunucudan gelen veriye bırakılır. */
    fun forgetSaved(groupIds: Set<String>?, date: LocalDate) {
        _marks.update { all ->
            all.filterNot { (k, v) -> v.state == MarkState.Saved && k.date == date && (groupIds == null || k.groupId in groupIds) }
        }
    }

    private fun startIfIdle(key: MarkKey, lane: Lane) {
        if (lane.running) return
        lane.running = true
        scope.launch { drain(key, lane) }
    }

    private suspend fun drain(key: MarkKey, lane: Lane) {
        while (true) {
            val p = lock.withLock {
                val next = lane.desired
                lane.desired = null
                if (next == null) lane.running = false else setRow(key, RowMark(next.status, MarkState.Saving))
                next
            } ?: return
            val outcome = try {
                if (p.viaSync) {
                    val op = AttendanceSyncOp(p.opId, key.groupId, key.date, p.recordedAt, listOf(AttendanceMark(key.participantId, p.status)))
                    Outcome.Synced(repo.syncAttendance(listOf(op)).single().let { it.status to it })
                } else {
                    Outcome.Saved(repo.saveAttendance(key.groupId, key.date, listOf(AttendanceMark(key.participantId, p.status))))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Outcome.Error(e)
            }
            var flushAfter = false
            lock.withLock {
                val superseded = lane.desired != null // yeni dokunuş geldi: onun sonucu gösterilecek
                when (outcome) {
                    is Outcome.Saved -> {
                        flushAfter = queued.isNotEmpty()
                        if (!superseded) setRow(key, RowMark(p.status, MarkState.Saved, outcome.entries.firstOrNull { it.participantId == key.participantId }))
                    }
                    is Outcome.Synced -> {
                        val (status, result) = outcome.result
                        when (status) {
                            SyncOpStatus.APPLIED, SyncOpStatus.DUPLICATE -> if (!superseded) setRow(key, RowMark(p.status, MarkState.Saved))
                            SyncOpStatus.PARTIAL -> {
                                // Sunucudaki kayıt cihazdakinden sonra değişmiş: o geçerli, ekran yeniden yükler.
                                if (!superseded) _marks.update { it - key }
                                _reload.tryEmit(key)
                            }
                            SyncOpStatus.REJECTED -> {
                                val message = if (result.errorCode == DayLock.PAST_DAY_LOCKED) AppText.classroomGecmisGunlerDegistirilemez()
                                else result.error ?: AppText.commonBeklenmeyenBirHataOlustu()
                                if (!superseded) setRow(key, RowMark(p.status, MarkState.Failed(message, retryable = false)))
                                _notices.tryEmit(message)
                            }
                        }
                    }
                    is Outcome.Error -> {
                        val e = outcome.error
                        if (e is ApiException && e.code == ApiException.NETWORK) {
                            if (!superseded) {
                                queued[key] = p.copy(viaSync = true)
                                persist()
                                setRow(key, RowMark(p.status, MarkState.Queued))
                            }
                        } else if (!superseded) {
                            val locked = e is ApiException && e.code == DayLock.PAST_DAY_LOCKED
                            setRow(key, RowMark(p.status, MarkState.Failed(e.userMessage(), retryable = !locked)))
                        }
                    }
                }
            }
            if (flushAfter) flush()
        }
    }

    private sealed interface Outcome {
        class Saved(val entries: List<AttendanceEntryDto>) : Outcome
        class Synced(val result: Pair<SyncOpStatus, app.kres.shared.model.AttendanceSyncResultDto>) : Outcome
        class Error(val error: Throwable) : Outcome
    }

    private fun setRow(key: MarkKey, row: RowMark) = _marks.update { it + (key to row) }

    private fun load() {
        val text = store.read(STORE_KEY) ?: return
        val ops = runCatching { json.decodeFromString(ListSerializer(AttendanceSyncOp.serializer()), text) }.getOrNull() ?: return
        ops.forEach { op ->
            val mark = op.marks.singleOrNull() ?: return@forEach
            val key = MarkKey(op.groupId, op.date, mark.participantId)
            queued[key] = Pending(mark.status, op.recordedAt, op.opId, viaSync = true)
            setRow(key, RowMark(mark.status, MarkState.Queued))
        }
    }

    private fun persist() {
        val ops = queued.map { (k, p) -> AttendanceSyncOp(p.opId, k.groupId, k.date, p.recordedAt, listOf(AttendanceMark(k.participantId, p.status))) }
        store.write(STORE_KEY, if (ops.isEmpty()) null else json.encodeToString(ListSerializer(AttendanceSyncOp.serializer()), ops))
    }

    private fun newOpId(): String = "att-" + (1..20).map { ID_CHARS[Random.nextInt(ID_CHARS.length)] }.joinToString("")

    companion object {
        const val STORE_KEY = "attendance.outbox.v1"
        const val FLUSH_EVERY_MILLIS = 20_000L
        private const val ID_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789"
    }
}
