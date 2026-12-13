package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.CreateFeePeriodRequest
import app.kres.shared.model.FeeChargeDto
import app.kres.shared.model.FeePeriodDto
import app.kres.shared.model.FeeStatus
import app.kres.shared.model.MessageTemplateDto
import app.kres.shared.model.SendFeeReminderRequest
import app.kres.shared.model.SendFeeReminderResponse
import app.kres.shared.model.SetPaymentRequest

/** Aidat yönetimi. Yalnızca FEES iznine sahip personel (müdür, muhasebe) kullanır. */
interface FeesRepository {
    suspend fun periods(): List<FeePeriodDto>
    suspend fun createPeriod(request: CreateFeePeriodRequest): FeePeriodDto
    suspend fun charges(periodId: String?, status: FeeStatus?): List<FeeChargeDto>
    suspend fun setPaid(chargeId: String, paid: Boolean, note: String?): FeeChargeDto
    suspend fun templates(): List<MessageTemplateDto>

    /** [chargeIds] boşsa tüm gecikmiş borçlara gönderilir. */
    suspend fun sendReminder(request: SendFeeReminderRequest): SendFeeReminderResponse
}

class RemoteFeesRepository(private val api: ApiClient) : FeesRepository {
    override suspend fun periods() = api.get(Api.feePeriods)

    override suspend fun createPeriod(request: CreateFeePeriodRequest) = api.send(Api.createFeePeriod, request)

    override suspend fun charges(periodId: String?, status: FeeStatus?) =
        api.get(Api.feeCharges, query = mapOf("periodId" to periodId, "status" to status?.name))

    override suspend fun setPaid(chargeId: String, paid: Boolean, note: String?) =
        api.send(Api.setPayment, SetPaymentRequest(paid, note), path = mapOf("chargeId" to chargeId))

    override suspend fun templates() = api.get(Api.feeTemplates)

    override suspend fun sendReminder(request: SendFeeReminderRequest) = api.send(Api.sendFeeReminder, request)
}
