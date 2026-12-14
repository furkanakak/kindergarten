package app.kres.shared.api

import app.kres.shared.model.AccessRules
import app.kres.shared.model.Feature
import app.kres.shared.model.OkResponse
import app.kres.shared.model.Permission
import app.kres.shared.model.PlatformRole
import app.kres.shared.model.Role
import app.kres.shared.model.StaffModule
import app.kres.shared.model.staffModule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * API sözleşmesinin kendi içinde tutarlı olduğu: sunucu rotaları, istemci çağrıları ve OpenAPI şeması bu listeden
 * türetildiği için buradaki bir çakışma üç tarafı birden bozar.
 */
class ApiContractTest {

    private val all = Api.all

    @Test
    fun method_and_path_pairs_are_unique() {
        val duplicates = all.groupBy { "${it.method} ${it.path}" }.filterValues { it.size > 1 }.keys
        assertTrue(duplicates.isEmpty(), "Aynı yöntem ve yolla iki uç nokta: $duplicates")
    }

    @Test
    fun operation_ids_are_unique() {
        val duplicates = all.groupBy { it.operationId }.filterValues { it.size > 1 }.keys
        assertTrue(duplicates.isEmpty(), "Aynı operationId: $duplicates")
    }

    @Test
    fun no_endpoint_is_listed_twice() {
        assertEquals(all.size, all.toSet().size)
        assertEquals(Api.organization.size + PlatformApi.all.size, all.size)
    }

    @Test
    fun every_path_is_under_api_and_has_no_trailing_slash() {
        all.forEach {
            assertTrue(it.path.startsWith("/api/"), it.path)
            assertTrue(!it.path.endsWith("/"), it.path)
            assertTrue(!it.path.contains("//"), it.path)
        }
    }

    @Test
    fun platform_endpoints_live_under_api_platform_and_organization_endpoints_do_not() {
        PlatformApi.all.forEach {
            assertEquals(Realm.PLATFORM, it.realm, it.path)
            assertTrue(it.path.startsWith("/api/platform/"), it.path)
        }
        Api.organization.forEach {
            assertEquals(Realm.ORGANIZATION, it.realm, it.path)
            assertTrue(!it.path.startsWith("/api/platform/"), it.path)
        }
    }

    @Test
    fun get_and_delete_have_no_request_body_and_post_put_do() {
        all.forEach {
            when (it.method) {
                HttpVerb.GET, HttpVerb.DELETE -> assertNull(it.request, "${it.method} ${it.path} gövde taşımamalı")
                HttpVerb.POST, HttpVerb.PUT -> assertTrue(it.request != null, "${it.method} ${it.path} gövde tanımlamalı")
            }
        }
    }

    @Test
    fun query_parameters_are_unique_and_never_clash_with_path_parameters() {
        all.forEach { e ->
            val names = e.query.map { it.name }
            assertEquals(names.size, names.toSet().size, "${e.path}: yinelenen sorgu parametresi")
            assertTrue(names.none { it in e.pathParams }, "${e.path}: sorgu ve yol parametresi çakışıyor")
            if (e.method != HttpVerb.GET) assertTrue(e.query.isEmpty() || e.method == HttpVerb.DELETE, "${e.path}: sorgu yalnız GET'te")
        }
    }

    @Test
    fun unauthenticated_endpoints_are_rate_limited_as_public_or_sensitive() {
        val open = all.filter { !it.authenticated }
        assertTrue(open.isNotEmpty())
        open.forEach {
            assertTrue(it.rateLimit == RateLimit.PUBLIC || it.rateLimit == RateLimit.SENSITIVE, "${it.path}: ${it.rateLimit}")
            assertNull(it.roles, "${it.path}: oturumsuz uç noktada rol olmaz")
            assertNull(it.permission, "${it.path}: oturumsuz uç noktada izin olmaz")
        }
    }

    @Test
    fun login_and_invite_redeem_use_the_sensitive_limit() {
        listOf(Api.login, Api.redeemInvite, Api.invitePreview, PlatformApi.login).forEach {
            assertEquals(RateLimit.SENSITIVE, it.rateLimit, it.path)
            assertTrue(!it.authenticated, it.path)
        }
    }

    @Test
    fun authenticated_endpoints_default_to_standard_limit() {
        assertEquals(RateLimit.STANDARD, Api.me.rateLimit)
        assertEquals(RateLimit.BULK, Api.sendFeeReminder.rateLimit)
    }

    @Test
    fun session_endpoints_work_before_consent_and_when_organization_is_closed() {
        assertTrue(Api.me.allowWithoutConsent && Api.me.allowWhenClosed)
        assertTrue(Api.logout.allowWithoutConsent && Api.logout.allowWhenClosed && Api.logout.accountLevel)
        assertTrue(Api.exportOrganization.allowWhenClosed)
    }

    @Test
    fun only_a_few_endpoints_survive_organization_closure() {
        val closed = Api.organization.filter { it.allowWhenClosed }.map { it.path }
        assertTrue(closed.size <= 5, "Kapalı kurumda çalışan uç nokta sayısı beklenenden fazla: $closed")
    }

    @Test
    fun account_level_endpoints_carry_no_role_permission_or_feature() {
        val accountLevel = all.filter { it.accountLevel }
        assertTrue(accountLevel.isNotEmpty())
        accountLevel.forEach {
            assertTrue(it.authenticated, it.path)
            assertNull(it.roles, it.path)
            assertNull(it.permission, it.path)
            assertNull(it.feature, it.path)
        }
    }

    @Test
    fun feature_endpoints_default_their_staff_module_from_the_feature() {
        // Özelliği olan her uç noktanın bir personel modülü vardır; yoksa yalnız muhasebe / yalnız servis kuralı işlemez.
        all.filter { it.feature != null }.forEach { assertTrue(it.module != null, it.path) }
        assertEquals(StaffModule.FEES, Api.feePeriods.module)
        assertEquals(Feature.FEES, Api.feePeriods.feature)
        assertEquals(Permission.FEES, Api.feePeriods.permission)
    }

    @Test
    fun guardian_only_endpoints_never_include_staff_roles() {
        assertEquals(setOf(Role.GUARDIAN), Api.participantFees.roles)
        all.mapNotNull { it.roles }.forEach { roles ->
            assertTrue(roles.isNotEmpty(), "Boş rol kümesi uç noktayı herkese kapatır")
        }
    }

    @Test
    fun admin_only_role_set_is_only_the_admin() {
        assertEquals(setOf(Role.ADMIN), AccessRules.ADMIN_ONLY)
        assertTrue(Role.GUARDIAN !in AccessRules.ALL_STAFF)
    }

    @Test
    fun platform_endpoints_only_use_platform_roles() {
        PlatformApi.all.forEach {
            assertNull(it.roles, it.path)
            assertNull(it.permission, it.path)
            assertNull(it.feature, it.path)
        }
        assertTrue(PlatformApi.all.any { it.platformRoles != null }, "Bazı platform uç noktaları role kısıtlı olmalı")
    }

    @Test
    fun path_params_are_extracted_in_order() {
        val e = Endpoint<Nothing, OkResponse>(HttpVerb.GET, "/api/groups/{groupId}/days/{date}", null, OkResponse.serializer(), "t", "s")
        assertEquals(listOf("groupId", "date"), e.pathParams)
    }

    @Test
    fun fill_replaces_every_path_param() {
        val e = Endpoint<Nothing, OkResponse>(HttpVerb.GET, "/api/groups/{groupId}/attendance", null, OkResponse.serializer(), "t", "s")
        assertEquals("/api/groups/g1/attendance", e.fill("groupId" to "g1"))
    }

    @Test
    fun fill_rejects_missing_params() {
        val e = Endpoint<Nothing, OkResponse>(HttpVerb.GET, "/api/groups/{groupId}/attendance", null, OkResponse.serializer(), "t", "s")
        assertFailsWith<IllegalArgumentException> { e.fill() }
    }

    @Test
    fun every_contract_path_can_be_filled() {
        all.forEach { e ->
            val filled = e.fill(*e.pathParams.map { it to "x" }.toTypedArray())
            assertTrue(!filled.contains('{'), filled)
        }
    }

    @Test
    fun operation_id_is_camel_case_from_method_and_path() {
        fun op(method: HttpVerb, path: String) = Endpoint<Nothing, OkResponse>(method, path, null, OkResponse.serializer(), "t", "s").operationId
        assertEquals("getGroupsGroupIdAttendance", op(HttpVerb.GET, "/api/groups/{groupId}/attendance"))
        assertEquals("getAuthInvitesCodeId", op(HttpVerb.GET, "/api/auth/invites/{code}"))
        assertEquals("deleteFeesFeePlan", op(HttpVerb.DELETE, "/api/fees/fee-plan"))
    }

    @Test
    fun default_rate_limit_follows_authentication() {
        val open = Endpoint<Nothing, OkResponse>(HttpVerb.GET, "/api/x", null, OkResponse.serializer(), "t", "s", authenticated = false)
        val closed = Endpoint<Nothing, OkResponse>(HttpVerb.GET, "/api/x", null, OkResponse.serializer(), "t", "s")
        assertEquals(RateLimit.PUBLIC, open.rateLimit)
        assertEquals(RateLimit.STANDARD, closed.rateLimit)
    }

    @Test
    fun constructor_rejects_inconsistent_realm_settings() {
        assertFailsWith<IllegalArgumentException> {
            Endpoint<Nothing, OkResponse>(HttpVerb.GET, "/api/x", null, OkResponse.serializer(), "t", "s", platformRoles = setOf(PlatformRole.ADMIN))
        }
        assertFailsWith<IllegalArgumentException> {
            Endpoint<Nothing, OkResponse>(HttpVerb.GET, "/api/platform/x", null, OkResponse.serializer(), "t", "s", realm = Realm.PLATFORM, roles = setOf(Role.ADMIN))
        }
        assertFailsWith<IllegalArgumentException> {
            Endpoint<Nothing, OkResponse>(HttpVerb.GET, "/api/x", null, OkResponse.serializer(), "t", "s", accountLevel = true, roles = setOf(Role.ADMIN))
        }
        assertFailsWith<IllegalArgumentException> {
            Endpoint<Nothing, OkResponse>(HttpVerb.GET, "/api/x", null, OkResponse.serializer(), "t", "s", accountLevel = true, authenticated = false)
        }
    }
}
