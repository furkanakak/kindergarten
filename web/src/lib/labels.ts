import type {
  AttendanceStatus,
  ConsentPurpose,
  Feature,
  FeeStatus,
  HandoverType,
  LegalDocumentKind,
  MealAmount,
  Mood,
  Permission,
  Role,
} from "@/api/schema";

/*
 * Sözleşmedeki enum değerlerinin Türkçe karşılıkları. `Record<Enum, string>` tipi sayesinde
 * sözleşmeye yeni bir değer eklenip `npm run api:generate` çalıştırılınca burası derlenmez ve eksik görünür.
 * Modül ve izin adları shared/.../Platform.kt ile aynıdır (şemada yer almıyorlar; bkz. README açık konular).
 */

export const featureLabel: Record<Feature, string> = {
  ATTENDANCE: "Yoklama",
  DAILY_REPORT: "Günlük rapor",
  MEDICATION: "İlaç takibi",
  MEDIA: "Fotoğraf ve video",
  ANNOUNCEMENTS: "Duyurular",
  EVENTS: "Etkinlik ve izin formu",
  MENU: "Yemek listesi",
  HANDOVER: "Teslim zinciri",
  POLLS: "Anket",
  MESSAGES: "Mesajlaşma",
  FEES: "Aidat takibi",
};

export const permissionLabel: Record<Permission, string> = {
  FEES: "Aidat yönetimi",
  ENROLLMENT: "Kayıt ve davet",
  ORG_BROADCAST: "Kurum geneli paylaşım",
  MENU: "Yemek listesi düzenleme",
  SETTINGS: "Kurum ayarları",
};

export const roleLabel: Record<Role, string> = {
  ADMIN: "Yönetici",
  TEACHER: "Öğretmen",
  STAFF: "Personel",
  DRIVER: "Servis",
  GUARDIAN: "Veli",
};

export const attendanceLabel: Record<AttendanceStatus, string> = {
  PRESENT: "Geldi",
  ABSENT: "Gelmedi",
  REPORTED_ABSENT: "Veli bildirdi: gelmeyecek",
  UNKNOWN: "İşaretlenmedi",
};

export const mealLabel: Record<MealAmount, string> = {
  ALL: "Hepsini yedi",
  MOST: "Çoğunu yedi",
  HALF: "Yarısını yedi",
  LITTLE: "Az yedi",
  NONE: "Yemedi",
};

export const moodLabel: Record<Mood, string> = {
  HAPPY: "Neşeli",
  CALM: "Sakin",
  TIRED: "Yorgun",
  UPSET: "Huzursuz",
  SICK: "Hasta",
};

export const handoverLabel: Record<HandoverType, string> = {
  ARRIVED: "Okula ulaştı",
  PICKED_UP: "Teslim edildi",
};

export const feeStatusLabel: Record<FeeStatus, string> = {
  PAID: "Ödendi",
  UNPAID: "Ödenmedi",
  OVERDUE: "Gecikmiş",
};

export const legalKindLabel: Record<LegalDocumentKind, string> = {
  PRIVACY_NOTICE: "Aydınlatma metni",
  EXPLICIT_CONSENT: "Açık rıza",
};

export const consentPurposeLabel: Record<ConsentPurpose, string> = {
  GENERAL: "Genel",
  MEDIA: "Fotoğraf ve video paylaşımı",
  HEALTH: "Sağlık verisi (ilaç, alerji)",
};
