package app.kres.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MetaRulesTest {

    @Test
    fun upload_kind_is_derived_from_content_type() {
        assertEquals(MediaKind.PHOTO, UploadRules.kindOf("image/jpeg"))
        assertEquals(MediaKind.VIDEO, UploadRules.kindOf("video/mp4"))
        assertNull(UploadRules.kindOf("application/pdf"))
        assertNull(UploadRules.kindOf("image/svg+xml"))
    }

    @Test
    fun photo_and_video_types_do_not_overlap() {
        assertTrue(UploadRules.photoContentTypes.intersect(UploadRules.videoContentTypes.toSet()).isEmpty())
        MediaKind.entries.forEach { kind -> UploadRules.allowedFor(kind).forEach { assertEquals(kind, UploadRules.kindOf(it)) } }
    }

    @Test
    fun notification_wire_names_are_unique_and_round_trip() {
        val wires = NotificationType.entries.map { it.wire }
        assertEquals(wires.size, wires.toSet().size)
        NotificationType.entries.forEach { assertEquals(it, NotificationType.fromWire(it.wire)) }
        assertNull(NotificationType.fromWire("unknown"))
    }

    @Test
    fun every_notification_type_names_its_data_keys() {
        NotificationType.entries.forEach { assertTrue(it.dataKeys.isNotEmpty(), it.name) }
    }

    @Test
    fun password_minimum_is_eight() {
        assertEquals(8, PASSWORD_MIN_LENGTH)
    }
}
