/**
 * Tanıtım sitesinin metinleri (onaylı "Klasik akış" yerleşimi, 15 Aralık 2026). Bölümler bu listelerden çizilir;
 * metin değişikliği yalnızca burada yapılır.
 */
import type { IconName } from "@/components/ui/icon";

export interface FeatureItem {
  title: string;
  text: string;
  icon: IconName;
  /** Şeker Bulut vurgu rengi (CSS değişkeni). */
  color: string;
}

export const features: FeatureItem[] = [
  { title: "Yoklama ve devam", text: "Öğretmen tek dokunuşla yoklama alır, internet yokken bile. Veli çocuğunun geldiğini anında görür.", icon: "att", color: "var(--lp-c4)" },
  { title: "Günlük rapor", text: "Yemeğini nasıl yedi, kaç saat uyudu, nasıl bir gün geçirdi. Akşam soracak soru kalmaz.", icon: "meal", color: "var(--lp-c1)" },
  { title: "İlaç ve aşı takibi", text: "Veli ilaç talimatını yazar, öğretmen verince işaretler. Aşı durumu tek ekranda.", icon: "med", color: "var(--lp-c5)" },
  { title: "Teslim ve servis", text: "Çocuğu kim aldı, servise bindi mi, eve teslim edildi mi. Her adım kayıtlı.", icon: "bus", color: "var(--lp-c2)" },
  { title: "Duyuru ve fotoğraf", text: "Etkinlik fotoğrafları sadece o çocuğun velilerine gider. Duyurular okunma bilgisiyle.", icon: "gal", color: "var(--lp-brand)" },
  { title: "Aidat takibi", text: "Kimin ödediği, kimin geciktiği tek listede. Hatırlatma tek tuşla.", icon: "fee", color: "var(--lp-c3)" },
  { title: "Anket", text: "Tek seçim, çoklu seçim ya da yorum. Gezi tarihi gibi kararlar dakikalar içinde.", icon: "poll", color: "var(--lp-c1)" },
  { title: "Takvim ve yemek listesi", text: "Aylık yemek listesi ve etkinlik takvimi velinin cebinde.", icon: "cal", color: "var(--lp-c4)" },
];

export const parentPoints = [
  "Günlük rapor: yemek, uyku, ruh hali",
  "Sadece çocuğunuzun olduğu fotoğraflar",
  "İlaç talimatı ve verildi bilgisi",
  "Servis ve teslim durumu",
];

export const schoolPoints = [
  "Tek dokunuşla yoklama, internet yokken de",
  "Aidat takibi ve hatırlatma",
  "Duyuru, anket, takvim, yemek listesi",
  "Müdür, öğretmen, muhasebe, servis için ayrı yetkiler",
];

export const privacyCards: { title: string; text: string; icon: IconName }[] = [
  { title: "Fotoğraf gizliliği", text: "Bir fotoğrafı yalnızca içindeki çocukların velileri görür.", icon: "cam" },
  { title: "Kurum verisi kurumda", text: "Platform ekibi çocukların bilgilerini göremez.", icon: "lock" },
  { title: "Teslim zinciri", text: "Çocuğu kimin aldığı, saatiyle birlikte kayıtlıdır.", icon: "pick" },
  { title: "KVKK", text: "Aydınlatma metni ve açık rıza uygulamanın içinde.", icon: "health" },
];

export interface FaqItem {
  question: string;
  answer: string;
  /** Yanıt henüz yazılmadı: sitede "doldurulacak" diye işaretli görünür. */
  placeholder?: boolean;
}

export const faqs: FaqItem[] = [
  { question: "Veli ve personel için ayrı uygulama mı var?", answer: "Hayır. Tek uygulama var, girişte rolünüze göre veli ya da personel ekranı açılır." },
  { question: "Çocuğumun fotoğraflarını kimler görebilir?", answer: "Sadece o fotoğraftaki çocukların velileri ve yetkili öğretmenler." },
  { question: "İki çocuğum farklı kreşlerde, tek uygulama yeter mi?", answer: "Evet. Uygulama içinden kurumlar arasında geçiş yapılır." },
  { question: "Öğretmenler bilgisayardan kullanabilir mi?", answer: "Evet. Windows ve Mac uygulaması var, telefondan da kullanılabilir." },
  { question: "İnternet yokken yoklama alınır mı?", answer: "Evet. Bağlantı gelince kendiliğinden gönderilir." },
  { question: "Verilerimiz nerede saklanıyor?", answer: "Buraya barındırma ve KVKK bilgisi yazılacak.", placeholder: true },
];

export const navLinks = [
  { href: "#ozellikler", label: "Özellikler" },
  { href: "#veliler", label: "Veliler" },
  { href: "#kresler", label: "Kreşler" },
  { href: "#sss", label: "SSS" },
  { href: "#iletisim", label: "İletişim" },
];
