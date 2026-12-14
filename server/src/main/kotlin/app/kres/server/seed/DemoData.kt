package app.kres.server.seed

import app.kres.shared.model.EventCoverPreset

/*
 * Demo verisinin metinleri. Yalnızca yerel geliştirmede (SEED_DEMO_DATA=true) kullanılır.
 * Kişiler hayalidir; e-posta adresleri ayrılmış ".test" alan adını kullanır, gerçek bir kutuya gitmez.
 */
object DemoData {
    /** Tüm demo hesaplarının şifresi. README'de de yazılı. */
    const val PASSWORD = "Kres2026!"
    val monthNames = listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")

    const val ORG_NAME = "Papatya Çocuk Evi"
    const val ORG_CITY = "İstanbul, Kadıköy"
    const val BRAND_COLOR = "#2F7D6D"
    /** Kuruma özel giriş adresi: /giris?kurum=papatya */
    const val ORG_SLUG = "papatya"

    data class Staff(val name: String, val email: String, val phone: String)

    val admin = Staff("Selin Aydın", "mudur@papatya.test", "0532 410 22 18")
    val accountant = Staff("Hakan Öztürk", "muhasebe@papatya.test", "0533 287 41 09")
    val driver = Staff("Mehmet Şahin", "servis@papatya.test", "0542 118 63 70")

    data class GroupSeed(val name: String, val ageRange: String, val color: String, val teacher: Staff, val birthYear: Int)

    val groups = listOf(
        GroupSeed("Papatyalar", "3-4 yaş", "#F2B84B", Staff("Elif Yılmaz", "elif@papatya.test", "0535 902 17 44"), 2022),
        GroupSeed("Gelincikler", "4-5 yaş", "#E0645C", Staff("Burak Demir", "burak@papatya.test", "0536 771 05 82"), 2021),
        GroupSeed("Laleler", "5-6 yaş", "#7C6BC4", Staff("Zeynep Kaya", "zeynep@papatya.test", "0537 344 90 16"), 2020),
    )

    val girlNames = listOf(
        "Defne", "Zeynep", "Elif", "Asel", "Ela", "Nehir", "Azra", "Duru", "Lina", "Mira", "Ada", "Eylül",
        "Öykü", "İpek", "Su", "Beren", "Çağla", "Melis", "Ceren", "Leyla", "Nil",
    )
    val boyNames = listOf(
        "Can", "Alp", "Ömer", "Aras", "Kerem", "Yusuf", "Efe", "Deniz", "Mert", "Arda", "Emir", "Kuzey",
        "Çınar", "Atlas", "Batu", "Rüzgar", "Tuna", "Poyraz", "Eren", "Barış", "Selim",
    )
    val surnames = listOf(
        "Çelik", "Arslan", "Koç", "Kurt", "Özdemir", "Aksoy", "Polat", "Erdoğan", "Yıldız", "Şimşek", "Aslan", "Güneş",
        "Doğan", "Kılıç", "Tekin", "Ünal", "Aydemir", "Karaca", "Bulut", "Sezer", "Uysal", "Taş", "Ateş", "Bozkurt",
        "Çakır", "Erdem", "Işık", "Kaplan", "Oral", "Sarı", "Tunç", "Yücel", "Akın", "Bayram", "Coşkun", "Duman",
        "Ekinci", "Gök", "Altun", "Keskin", "Önal", "Pekel",
    )
    val motherNames = listOf("Ayşe", "Fatma", "Merve", "Esra", "Gizem", "Büşra", "Derya", "Seda", "Pınar", "Burcu", "Hande", "Tuğba", "Özlem", "Sibel", "Gamze", "Ebru")
    val fatherNames = listOf("Murat", "Emre", "Serkan", "Onur", "Kaan", "Tolga", "Volkan", "Cem", "Uğur", "Erkan", "Sinan", "Barış", "Okan", "Levent", "Gökhan", "Hakan")

    val allergies = listOf("Fıstık alerjisi", "Laktoz intoleransı", "Yumurta alerjisi", "Çilek alerjisi", "Gluten hassasiyeti")
    val busStops = listOf("Moda Cd. eczane önü", "Bahariye park girişi", "Fenerbahçe durak", "Kalamış sahil", "Acıbadem köprü altı")
    val childNotes = listOf(
        "Öğle uykusunda battaniyesini ister.", "Sol elini kullanıyor.", "Kardeşi yeni doğdu, uyum dönemi.",
        "Gözlük kullanıyor, oyun saatinde çıkarılabilir.", "Yüksek seslerden çekiniyor.",
    )

    val teacherNotes = listOf(
        "Bugün parmak boyasıyla sonbahar ağacı yaptı, çok keyif aldı.",
        "Arkadaşlarıyla blok oyununda kule kurdu, paylaşmayı çok güzel başardı.",
        "Şarkı saatinde en önde dans etti.",
        "Bahçede kum havuzunda uzun süre oynadı.",
        "Hikâye saatinde soruları heyecanla cevapladı.",
        "Öğle uykusuna dalması biraz zaman aldı ama dinlenmiş uyandı.",
        "Yeni bir arkadaşla tanıştı, birlikte yap-boz tamamladılar.",
        "Drama etkinliğinde aslan rolünü üstlendi.",
        "Sabah biraz duygusaldı, oyunla birlikte keyfi yerine geldi.",
        "Makas kullanımında çok ilerledi, kendi şeklini kesti.",
        "Renkleri İngilizce saymayı öğrendi.",
        "Meyve tabağını sonuna kadar bitirdi.",
    )

    val photoCaptions = listOf(
        "Bahçede sonbahar yaprakları topladık", "Parmak boyası atölyesi", "Blok oyunlarında kule yarışması",
        "Müzik saatinde ritim çalışması", "Kum havuzunda kale yaptık", "Hikâye saati: Kırmızı Başlıklı Kız",
        "Sebze bahçemize marul diktik", "Drama: Ormandaki hayvanlar", "Yap-boz köşesinde ekip çalışması",
        "Kurabiye yaptık, mutfak çok tatlı koktu", "Sabah sporu ve esneme", "Kukla gösterisine hazırlık",
        "Doğum günü kutlaması", "Kâğıttan kuş yaptık", "Lego ile şehir kurduk", "Su oyunları",
        "Bilim köşesi: Mıknatıs deneyi", "Resim sergisi hazırlığı",
    )

    data class Announcement(val title: String, val body: String, val daysAgo: Int, val orgWide: Boolean)

    val announcements = listOf(
        Announcement(
            "Yılbaşı kutlaması", "Sevgili veliler, 31 Aralık Perşembe günü sınıflarımızda küçük bir yılbaşı kutlaması yapacağız. " +
                "Çocuklarımız isterse kostümleriyle gelebilir. Kutlamanın ardından saat 15:00'te çıkış yapılacaktır.", 1, true,
        ),
        Announcement("Grip salgını hakkında", "Son günlerde grip vakaları arttı. Ateşi 38°C üzerinde olan çocuklarımızı lütfen okula göndermeyin; ateş düştükten 24 saat sonra dönüş yapabilirler.", 3, true),
        Announcement("Yedek kıyafet", "Havalar soğudu; lütfen çantalara bir takım yedek kıyafet ve yağmurluk koyalım. Kıyafetlere isim yazarsanız karışmasını önlemiş oluruz.", 5, false),
        Announcement("Kitap günü", "Her cuma çocuklarımız evden sevdikleri bir kitabı getirebilir. Kitap saatinde arkadaşlarına tanıtacaklar.", 8, false),
        Announcement("Servis saatleri değişti", "Pazartesiden itibaren sabah servisi 08:15'te, akşam servisi 17:30'da hareket edecektir.", 12, true),
    )

    data class EventSeed(
        val title: String, val description: String, val inDays: Int, val hour: Int, val durationHours: Int, val location: String,
        val consent: Boolean, val orgWide: Boolean, val cover: EventCoverPreset? = null,
    )

    val events = listOf(
        EventSeed("Hayvanat bahçesi gezisi", "Darıca Hayvanat Bahçesi'ne servisle gideceğiz. Öğle yemeği okul tarafından hazırlanacak. Rahat ayakkabı ve şapka önerilir.", 6, 9, 6, "Darıca Hayvanat Bahçesi", true, false, EventCoverPreset.TRIP),
        EventSeed("Yılbaşı kutlaması", "Sınıflarda müzik, dans ve hediye paylaşımı. Veliler 14:00'ten itibaren katılabilir.", 17, 13, 2, "Okul bahçesi ve sınıflar", false, true, EventCoverPreset.CELEBRATION),
        EventSeed("Veli toplantısı", "Ara dönem gelişim değerlendirmesi. Her veliyle 10 dakikalık birebir görüşme yapılacaktır.", 10, 17, 2, "Toplantı salonu", false, true, EventCoverPreset.MEETING),
        EventSeed("Çocuk tiyatrosu", "\"Uykucu Ayıcık\" oyunu için tiyatroya gideceğiz.", 24, 10, 3, "Kadıköy Halk Eğitim Tiyatro Salonu", true, false, EventCoverPreset.THEATER),
        EventSeed("Diş sağlığı semineri", "Diş hekimi Dr. Gül Erten çocuklarımıza diş fırçalamayı oyunla anlatacak.", -4, 11, 1, "Çok amaçlı salon", false, true),
    )

    data class MenuSeed(val breakfast: String, val lunch: String, val snack: String)

    val menus = listOf(
        MenuSeed("Haşlanmış yumurta, beyaz peynir, zeytin, domates, tam buğday ekmeği", "Mercimek çorbası, tavuklu pilav, cacık", "Elma dilimleri, galeta"),
        MenuSeed("Menemen, kaşar peyniri, salatalık, süt", "Ezogelin çorbası, fırında köfte, patates püresi", "Sütlaç"),
        MenuSeed("Bal-tereyağı, peynir, zeytin, ıhlamur", "Domates çorbası, etli kuru fasulye, bulgur pilavı, yoğurt", "Muz, bisküvi"),
        MenuSeed("Haşlanmış yumurta, labne, havuç dilimleri, süt", "Yayla çorbası, sebzeli tavuk sote, makarna", "Kek, ayran"),
        MenuSeed("Peynirli omlet, domates, salatalık, ıhlamur", "Tarhana çorbası, fırın balık, salata", "Mandalina, grissini"),
        MenuSeed("Simit, beyaz peynir, zeytin, süt", "Sebze çorbası, kıymalı ıspanak, yoğurt", "Muhallebi"),
        MenuSeed("Pişi, peynir, domates, ıhlamur", "Şehriye çorbası, nohut yemeği, pirinç pilavı, turşu", "Armut, kraker"),
        MenuSeed("Yulaf lapası, ceviz, muz", "Mercimek köftesi, ayran, mevsim salatası", "Puding"),
    )

    data class PollSeed(val question: String, val options: List<String>, val multiple: Boolean, val orgWide: Boolean)

    val polls = listOf(
        PollSeed("Yılbaşı kutlamasına katılabilecek misiniz?", listOf("Evet, iki kişi", "Evet, bir kişi", "Katılamıyoruz"), false, true),
        PollSeed("Bahar dönemi için hangi atölyeyi istersiniz?", listOf("Bale", "Satranç", "Robotik kodlama", "Seramik"), true, true),
        PollSeed("Veli toplantısı için hangi saat uygun?", listOf("17:00", "18:00", "19:00"), false, false),
    )

    val conversations = listOf(
        listOf(
            "G" to "Merhaba Elif Hanım, Defne bu sabah biraz öksürüyordu. Gün içinde takip edebilir misiniz?",
            "T" to "Merhaba Ayşe Hanım, tabii ki. Şu an keyfi yerinde, ateşi yok. Öğleden sonra tekrar haber veririm.",
            "T" to "Öğle uykusunu güzel uyudu, öksürüğü azaldı. İçiniz rahat olsun.",
            "G" to "Çok teşekkür ederim!",
        ),
        listOf(
            "G" to "Kerem'in yedek kıyafetini çantasına koyduk, mavi poşette.",
            "T" to "Teşekkürler, dolabına yerleştirdim.",
        ),
        listOf(
            "T" to "Merhaba, Azra bugün resim etkinliğinde çok güzel bir ağaç çizdi, fotoğrafını paylaştım.",
            "G" to "Gördük, çok mutlu olduk. Evde de durmadan çiziyor :)",
            "T" to "Ne güzel! Yeteneğini destekleyelim.",
        ),
        listOf(
            "G" to "Can yarın dişçiye gideceği için 11:00'de çıkış yapacak, babası alacak.",
            "T" to "Not aldım, teslim listesine ekledim. Geçmiş olsun şimdiden.",
        ),
    )

    data class Template(val title: String, val body: String)

    val generalTemplates = listOf(
        Template("Gün sonu bilgisi", "Sayın {veli}, {cocuk} bugün çok keyifli bir gün geçirdi. Ayrıntılar günlük raporda. Sevgiler, {ogretmen}"),
        Template("Malzeme hatırlatması", "Sayın {veli}, yarın {sinif} sınıfında boyama etkinliği var; {cocuk} için yedek kıyafet göndermenizi rica ederiz."),
        Template("Toplantı daveti", "Sayın {veli}, {tarih} itibarıyla veli toplantısı takvimimiz açıklandı. {kurum}"),
    )

    val bulletinBody = """
        Bu ay sınıflarımızda kış mevsimini, kar tanelerinin şekillerini ve hayvanların kışa nasıl hazırlandığını konuştuk.

        Papatyalar sınıfı ritim çalışmalarına başladı; Zambaklar sınıfı ilk kukla gösterisini hazırladı.

        Yeni yıl kutlamamız ayın son haftasında yapılacak. Ayrıntılar etkinlik takviminde.
    """.trimIndent()

    /** Seed için tek sayfalık, geçerli küçük bir PDF (yalnızca ASCII başlık). */
    fun samplePdf(title: String): ByteArray {
        val text = title.filter { it.code in 32..126 && it != '(' && it != ')' && it != '\\' }
        val content = "BT /F1 18 Tf 72 720 Td ($text) Tj ET"
        val objects = listOf(
            "<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
            "<< /Length ${content.length} >>\nstream\n$content\nendstream",
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
        )
        val out = StringBuilder("%PDF-1.4\n")
        val offsets = objects.mapIndexed { i, body ->
            val offset = out.length
            out.append("${i + 1} 0 obj\n$body\nendobj\n")
            offset
        }
        val xref = out.length
        out.append("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { out.append(it.toString().padStart(10, '0')).append(" 00000 n \n") }
        out.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        return out.toString().toByteArray(Charsets.US_ASCII)
    }

    val feeTemplates = listOf(
        Template("Nazik hatırlatma", "Sayın {veli}, {cocuk} için {donem} dönemi aidatı ({tutar}) son ödeme tarihi {sonOdeme} idi. Ödemeyi yaptıysanız bu mesajı dikkate almayınız. Teşekkür ederiz."),
        Template("İkinci hatırlatma", "Sayın {veli}, {cocuk} için {donem} aidatı ({tutar}) henüz ödenmemiş görünüyor. Bir sorun varsa lütfen bizimle iletişime geçin."),
        Template("Yeni dönem bilgisi", "Sayın {veli}, {donem} dönemi aidatı {tutar} olarak belirlenmiştir. Son ödeme tarihi {sonOdeme}."),
    )

    /**
     * Aydınlatma metni ŞABLONU. Hukuki metin değildir; canlıya çıkmadan önce kurumun avukatı /
     * KVKK danışmanı tarafından kuruma göre düzenlenmelidir (bkz. docs/kvkk.md).
     */
    fun privacyNotice(org: String) = """
        Bu metin, 6698 sayılı Kişisel Verilerin Korunması Kanunu ("KVKK") kapsamında veri sorumlusu sıfatıyla $org tarafından hazırlanmıştır.

        İşlenen veriler: Veli ve çocuğun kimlik ve iletişim bilgileri, çocuğun devam durumu, günlük bakım bilgileri (yemek, uyku, ruh hali), sağlık bilgileri (ilaç talimatı, alerji), teslim kayıtları, aidat bilgileri ve uygulama içi yazışmalar.

        İşleme amaçları: Okul öncesi eğitim ve bakım hizmetinin yürütülmesi, çocuğun güvenliğinin sağlanması, veliyle iletişim ve sözleşmeden doğan yükümlülüklerin yerine getirilmesi.

        Hukuki sebepler: Sözleşmenin kurulması ve ifası, hukuki yükümlülük, meşru menfaat ve gereken hâllerde açık rıza (KVKK m.5 ve m.6).

        Aktarım: Veriler, hizmetin sunulması için kullanılan barındırma ve bildirim hizmeti sağlayıcılarına, sözleşme ve gizlilik yükümlülükleri çerçevesinde aktarılabilir.

        Haklarınız: KVKK m.11 kapsamındaki haklarınızı (bilgi talep etme, düzeltme, silme vb.) kuruma yazılı olarak başvurarak kullanabilirsiniz.
    """.trimIndent()

    fun mediaConsent(org: String) = """
        $org tarafından çocuğumun okul etkinlikleri sırasında çekilen fotoğraf ve videolarının, yalnızca bu uygulama üzerinden ve yalnızca çocuğumun velilerine gösterilmek üzere işlenmesine açık rıza veriyorum.

        Fotoğraf ve videolar herkese açık paylaşılmaz, sosyal medyada yayınlanmaz ve üçüncü kişilere aktarılmaz.

        Bu rızayı vermek zorunlu değildir. Rıza vermezseniz çocuğunuz fotoğraf ve videolara etiketlenmez. Rızanızı uygulamanın Ayarlar bölümünden dilediğiniz zaman geri alabilirsiniz.
    """.trimIndent()

    fun healthConsent(org: String) = """
        Çocuğumun ilaç talimatı, alerji ve benzeri sağlık verilerinin, okulda bakımının güvenli şekilde sağlanması amacıyla $org personeli tarafından işlenmesine açık rıza veriyorum.

        Bu bilgiler yalnızca çocuğun sınıf öğretmenleri ve kurum yönetimi tarafından görülebilir.
    """.trimIndent()
}
