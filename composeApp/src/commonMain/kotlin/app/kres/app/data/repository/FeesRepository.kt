package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.CreateFeePeriodRequest
import app.kres.shared.model.FeeChargeDto
import app.kres.shared.model.FeePeriodDto
import app.kres.shared.model.FeePlanDto
import app.kres.shared.model.FeeStatus
import app.kres.shared.model.MessageTemplateDto
import app.kres.shared.model.OkResponse
import app.kres.shared.model.RemindUnpaidResponse
import app.kres.shared.model.SaveFeePlanRequest
import app.kres.shared.model.SendFeeReminderRequest
import app.kres.shared.model.SendFeeReminderResponse
import app.kres.shared.model.SetPaymentRequest

/**
 * Aidat yönetimi. Yalnızca FEES iznine sahip personel (müdür, muhasebe) kullanır. Aylık borçları sunucu kendisi
 * yazar; uygulama ayı seçer, ödendi / ödenmedi işaretler, hatırlatır ve tek seferlik borç açar.
 */
interface FeesRepository {
    suspend fun periods(): List<FeePeriodDto>
    suspend fun createPeriod(request: CreateFeePeriodRequest): FeePeriodDto
    suspend fun charges(periodId: String?, status: FeeStatus?): List<FeeChargeDto>

    /** Ayın borçları (YYYY-AA): aylık aidatlar ve son ödeme günü o aya düşen tek seferlik borçlar. */
    suspend fun monthCharges(month: String): List<FeeChargeDto>

    /** Bir çocuğun bütün borçları, yeniden eskiye. */
    suspend fun childCharges(participantId: String): List<FeeChargeDto>
    suspend fun setPaid(chargeId: String, paid: Boolean, note: String?): FeeChargeDto
    suspend fun templates(): List<MessageTemplateDto>

    /** [chargeIds] boşsa tüm gecikmiş borçlara gönderilir. */
    suspend fun sendReminder(request: SendFeeReminderRequest): SendFeeReminderResponse

    /** "Hepsine hatırlat": ayın ödenmemiş borçları için her veliye kişisel tek mesaj. */
    suspend fun remindUnpaid(month: String): RemindUnpaidResponse

    /** Çocuğun aylık aidatı ve ödeme günü (1-31). */
    suspend fun savePlan(participantId: String, amountKurus: Long, dueDay: Int): FeePlanDto
}

class RemoteFeesRepository(private val api: ApiClient) : FeesRepository {
    override suspend fun periods() = api.get(Api.feePeriods)

    override suspend fun createPeriod(request: CreateFeePeriodRequest) = api.send(Api.createFeePeriod, request)

    override suspend fun charges(periodId: String?, status: FeeStatus?) =
        api.get(Api.feeCharges, query = mapOf("periodId" to periodId, "status" to status?.name))

    override suspend fun monthCharges(month: String) = api.get(Api.feeCharges, query = mapOf("month" to month))

    override suspend fun childCharges(participantId: String) = api.get(Api.feeCharges, query = mapOf("participantId" to participantId))

    override suspend fun setPaid(chargeId: String, paid: Boolean, note: String?) =
        api.send(Api.setPayment, SetPaymentRequest(paid, note), path = mapOf("chargeId" to chargeId))

    override suspend fun templates() = api.get(Api.feeTemplates)

    override suspend fun sendReminder(request: SendFeeReminderRequest) = api.send(Api.sendFeeReminder, request)

    override suspend fun remindUnpaid(month: String) = api.send(Api.remindUnpaid, OkResponse(), path = mapOf("month" to month))

    override suspend fun savePlan(participantId: String, amountKurus: Long, dueDay: Int) =
        api.send(Api.saveFeePlan, SaveFeePlanRequest(amountKurus, dueDay), path = mapOf("participantId" to participantId))
}
