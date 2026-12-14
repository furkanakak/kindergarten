package app.kres.shared.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/*
 * Servis rotaları. Servis görevlisi (ya da servis paketi verilen öğretmen / personel) yalnızca kendi rotasındaki
 * çocukları görür: adı, fotoğrafı, durağı, o günkü yoklama durumu ve teslim zinciri. Sağlık, günlük bakım,
 * fotoğraf galerisi ve aidat servise kapalıdır. Rotayı ve görevlisini müdür belirler.
 */

@Serializable
data class RouteStopDto(
    val participantId: String,
    val participantName: String,
    val groupId: String,
    val groupName: String,
    val photoUrl: String? = null,
    /** Durak / adres tarifi, ör. "Moda Cd. eczane önü". */
    val stopName: String? = null,
    /** Rotadaki sıra (0'dan başlar). */
    val position: Int,
)

@Serializable
data class RouteDriverDto(val userId: String, val displayName: String)

@Serializable
data class TransportRouteDto(
    val id: String,
    val name: String,
    val drivers: List<RouteDriverDto>,
    val stops: List<RouteStopDto>,
)

@Serializable
data class RouteStopInput(val participantId: String, val stopName: String? = null)

/** Rotayı oluşturur ya da tamamen yeniler. Duraklar verildiği sırayla dizilir. */
@Serializable
data class SaveRouteRequest(
    val name: String,
    /** Rotayı süren kişiler: servis görevlisi ya da servis paketi verilmiş personel. */
    val driverIds: List<String>,
    val stops: List<RouteStopInput>,
)

/** Rotanın bir günü: her durakta çocuğun yoklama durumu ve teslim kayıtları. */
@Serializable
data class RouteDayStopDto(
    val stop: RouteStopDto,
    val attendance: AttendanceStatus,
    /** Veli "gelmeyecek" bildirdiyse notu. */
    val guardianNote: String? = null,
    val handovers: List<HandoverDto>,
)

@Serializable
data class RouteDayDto(
    val route: TransportRouteDto,
    val date: LocalDate,
    val stops: List<RouteDayStopDto>,
)
