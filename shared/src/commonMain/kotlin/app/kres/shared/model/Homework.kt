package app.kres.shared.model

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/*
 * Ödev takibi. Öğretmen bir sınıfa ya da sınıftan seçtiği çocuklara ödev verir (başlık, açıklama, fotoğraflar, isteğe
 * bağlı teslim günü). Veli kendi çocuğu için "Yaptık" işaretler, geri alabilir ve isteğe bağlı bir fotoğraf ekler.
 * Not verilmez. Personel her ödevde kaç çocuğun yaptığını ("12/20 yaptı") ve kimin yapıp kimin yapmadığını görür.
 *
 * Fotoğraflar görsel yüklemesiyle aynı üç adımdan geçer (bkz. Uploads.kt): süreli yükleme linki → dosya doğrudan
 * depolamaya → tamamla. Linkler süreli ve imzalıdır; yalnızca ödevi görebilene verilir.
 */

/** Öğretmenin eklediği fotoğraf. [url] süreli imzalı adrestir, saklanmaz. */
@Serializable
data class HomeworkPhotoDto(val id: String, val url: String)

/**
 * Ödevin bir çocuktaki durumu. Personel ayrıntısında kapsamındaki bütün hedef çocuklar, velide yalnızca kendi çocukları.
 * [proofPhotoUrl]: velinin eklediği fotoğrafın süreli adresi (yoksa null).
 */
@Serializable
data class HomeworkChildDto(
    val participantId: String,
    val firstName: String,
    val lastName: String,
    val groupName: String,
    val done: Boolean,
    val doneAt: Instant? = null,
    val doneByName: String? = null,
    val proofPhotoUrl: String? = null,
)

@Serializable
data class HomeworkDto(
    val id: String,
    val groupId: String,
    val groupName: String,
    val title: String,
    val description: String = "",
    val dueDate: LocalDate? = null,
    /** Bütün sınıfa mı verildi (yoksa sınıftan seçilen çocuklara). */
    val wholeClass: Boolean = true,
    val photos: List<HomeworkPhotoDto> = emptyList(),
    val createdAt: Instant,
    val createdByName: String = "",
    /** Hedef çocuk sayısı: personelde kapsamındaki hedefler, velide kendi hedeflenen çocukları. */
    val targetCount: Int = 0,
    /** Bunlardan "Yaptık" işaretlenenler. */
    val doneCount: Int = 0,
    /** Personel listesinde boş; ayrıntıda ve velide dolu (bkz. [HomeworkChildDto]). */
    val children: List<HomeworkChildDto> = emptyList(),
)

/**
 * Yeni ödev. [participantIds] boşsa sınıfın bütün (etkin) çocuklarına; doluysa yalnızca bunlara (hepsi [groupId]
 * sınıfında olmalı). [dueDate] verilirse kurumun bugününden önce olamaz.
 */
@Serializable
data class CreateHomeworkRequest(
    val groupId: String,
    val title: String,
    val description: String = "",
    val dueDate: LocalDate? = null,
    val participantIds: List<String> = emptyList(),
) {
    companion object {
        const val MAX_TITLE = 120
        const val MAX_DESCRIPTION = 2000
        /** Bir ödevdeki en çok fotoğraf. */
        const val MAX_PHOTOS = 6
    }
}

/** Ödev fotoğrafı ya da velinin "yaptık" fotoğrafı için süreli yükleme linki. Tamamlanınca görünür. */
@Serializable
data class HomeworkUploadTicket(
    val photoId: String,
    val uploadUrl: String,
    val method: String,
    val headers: Map<String, String>,
    val expiresAt: Instant,
)
