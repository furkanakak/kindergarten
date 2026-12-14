/**
 * Bu dosya scripts/generate-api.mjs tarafından ../api/openapi.json'dan (x-enum-labels) üretilir. Elle düzenlenmez.
 * Etiketlerin kaynağı shared/.../model/ altındaki enum'ların `title` alanıdır.
 */
import type * as S from "./schema";

export const enumLabels = {
  AllergySeverity: {"MILD":"Hafif","MODERATE":"Orta","SEVERE":"Ağır (acil müdahale)"},
  ApprovalKind: {"TRIP":"Gezi izni","PHOTO":"Fotoğraf izni","OTHER":"Diğer onay"},
  AttendanceStatus: {"PRESENT":"Geldi","ABSENT":"Gelmedi","REPORTED_ABSENT":"Veli bildirdi: gelmeyecek","UNKNOWN":"İşaretlenmedi"},
  BulletinStatus: {"DRAFT":"Taslak","PUBLISHED":"Yayında"},
  ComposeChannel: {"IN_APP":"Uygulama bildirimi","SMS":"SMS"},
  ConsentDecision: {"APPROVED":"İzin verildi","DECLINED":"İzin verilmedi"},
  ConsentPurpose: {"GENERAL":"Genel","MEDIA":"Fotoğraf ve video paylaşımı","HEALTH":"Sağlık verisi (ilaç, alerji)"},
  DeletionMode: {"SCHEDULED":"Bekleme süresi sonunda","IMMEDIATE":"Platform yöneticisi hemen sildi"},
  DevelopmentDomain: {"MOTOR":"Motor gelişim","LANGUAGE":"Dil gelişimi","COGNITIVE":"Bilişsel gelişim","SOCIAL_EMOTIONAL":"Sosyal-duygusal gelişim","SELF_CARE":"Öz bakım becerileri"},
  DevelopmentLevel: {"EMERGING":"Desteklenmeli","DEVELOPING":"Gelişiyor","ACHIEVED":"Kazanıldı","ADVANCED":"Yaşının üzerinde"},
  EventCoverPreset: {"CELEBRATION":"Kutlama","BIRTHDAY":"Doğum günü","TRIP":"Gezi","NATURE":"Doğa","SPORTS":"Spor","ART":"Sanat","MUSIC":"Müzik","THEATER":"Tiyatro","SCIENCE":"Bilim","MEETING":"Veli toplantısı","HOLIDAY":"Bayram ve tatil"},
  Feature: {"ATTENDANCE":"Yoklama","DAILY_REPORT":"Günlük rapor","MEDICATION":"İlaç takibi","MEDIA":"Fotoğraf ve video","ANNOUNCEMENTS":"Duyurular","EVENTS":"Etkinlik ve izin formu","MENU":"Yemek listesi","HANDOVER":"Teslim zinciri","POLLS":"Anket","MESSAGES":"Mesajlaşma","FEES":"Aidat takibi","VACCINATION":"Aşı takibi","HEALTH_CARD":"Sağlık kartı","SLEEP":"Uyku takibi","PRE_REGISTRATION":"Ön kayıt","DEVELOPMENT":"Gelişim takibi","BULLETIN":"Bülten","DOCUMENTS":"Döküman paylaşımı","APPROVALS":"Veli onayları"},
  FeeStatus: {"PAID":"Ödendi","UNPAID":"Bekliyor","OVERDUE":"Gecikti"},
  HandoverType: {"ARRIVED":"Okula ulaştı","PICKED_UP":"Teslim edildi"},
  ImageUploadPurpose: {"USER_PHOTO":"Profil fotoğrafı","PARTICIPANT_PHOTO":"Çocuk fotoğrafı","EVENT_COVER":"Etkinlik kapağı","VIDEO_THUMBNAIL":"Video küçük resmi"},
  InvoiceStatus: {"PAID":"Ödendi","OPEN":"Bekliyor","OVERDUE":"Gecikti"},
  LegalDocumentKind: {"PRIVACY_NOTICE":"Aydınlatma metni","EXPLICIT_CONSENT":"Açık rıza"},
  MealAmount: {"ALL":"Hepsini yedi","MOST":"Çoğunu yedi","HALF":"Yarısını yedi","LITTLE":"Az yedi","NONE":"Yemedi"},
  MediaKind: {"PHOTO":"Fotoğraf","VIDEO":"Video"},
  MessagePlaceholder: {"GUARDIAN":"Velinin adı soyadı","CHILD":"Çocuğun adı","CHILD_FULL":"Çocuğun adı soyadı","GROUP":"Çocuğun sınıfı","SENDER":"Gönderenin adı","ORGANIZATION":"Kurumun adı","DATE":"Bugünün tarihi (GG.AA.YYYY)"},
  Mood: {"HAPPY":"Neşeli","CALM":"Sakin","TIRED":"Yorgun","UPSET":"Huzursuz","SICK":"Hasta"},
  NotificationCategory: {"DAILY":"Günlük akış","HEALTH":"Sağlık","MEDIA":"Fotoğraf ve video","COMMUNITY":"Duyuru, etkinlik ve onaylar","MESSAGES":"Mesajlar","FEES":"Aidat","INSTITUTION":"Kurum"},
  OrganizationStatus: {"TRIAL":"Deneme","ACTIVE":"Aktif","SUSPENDED":"Pasif","CANCELLED":"Kapatıldı"},
  PasswordTokenPurpose: {"SETUP":"Hesap açılışı","RESET":"Şifre sıfırlama"},
  PaymentMethod: {"CASH":"Nakit","TRANSFER":"Havale / EFT","CARD":"Kart"},
  Permission: {"FEES":"Muhasebe paketi","TRANSPORT":"Servis paketi","ENROLLMENT":"Kayıt bilgisi ve davet","ORG_BROADCAST":"Kurum geneli paylaşım","MENU":"Yemek listesi düzenleme","REPORTS":"Raporlar","SETTINGS":"Kurum ayarları","STAFF":"Personel yönetimi"},
  PickupPersonKind: {"GUARDIAN":"Veli","AUTHORIZED":"Yetkili kişi"},
  PlatformRole: {"ADMIN":"Platform yöneticisi","SUPPORT":"Destek","FINANCE":"Finans"},
  PollKind: {"SINGLE":"Tek seçmeli","MULTIPLE":"Çok seçmeli","TEXT":"Yazılı yanıt"},
  PreRegistrationStatus: {"PENDING":"Bekliyor","APPROVED":"Onaylandı","REJECTED":"Reddedildi"},
  Role: {"ADMIN":"Yönetici","TEACHER":"Öğretmen","STAFF":"Personel","DRIVER":"Servis görevlisi","GUARDIAN":"Veli"},
  StaffAccessAction: {"CREATED":"Hesap açıldı","ROLE_CHANGED":"Rol değişti","PERMISSION_GRANTED":"İzin verildi","PERMISSION_REVOKED":"İzin geri alındı","DEACTIVATED":"Sistemden çıkarıldı","REACTIVATED":"Hesap geri açıldı"},
  SyncOpStatus: {"APPLIED":"Uygulandı","PARTIAL":"Kısmen uygulandı","DUPLICATE":"Daha önce uygulandı","REJECTED":"Reddedildi"},
  TemplateCategory: {"GENERAL":"Genel","FEE":"Aidat"},
  VaccinationStatus: {"DONE":"Yapıldı","PLANNED":"Planlandı","OVERDUE":"Gecikti"},
} as const satisfies { AllergySeverity: Record<S.AllergySeverity, string>; ApprovalKind: Record<S.ApprovalKind, string>; AttendanceStatus: Record<S.AttendanceStatus, string>; BulletinStatus: Record<S.BulletinStatus, string>; ComposeChannel: Record<S.ComposeChannel, string>; ConsentDecision: Record<S.ConsentDecision, string>; ConsentPurpose: Record<S.ConsentPurpose, string>; DeletionMode: Record<S.DeletionMode, string>; DevelopmentDomain: Record<S.DevelopmentDomain, string>; DevelopmentLevel: Record<S.DevelopmentLevel, string>; EventCoverPreset: Record<S.EventCoverPreset, string>; Feature: Record<S.Feature, string>; FeeStatus: Record<S.FeeStatus, string>; HandoverType: Record<S.HandoverType, string>; ImageUploadPurpose: Record<S.ImageUploadPurpose, string>; InvoiceStatus: Record<S.InvoiceStatus, string>; LegalDocumentKind: Record<S.LegalDocumentKind, string>; MealAmount: Record<S.MealAmount, string>; MediaKind: Record<S.MediaKind, string>; MessagePlaceholder: Record<S.MessagePlaceholder, string>; Mood: Record<S.Mood, string>; NotificationCategory: Record<S.NotificationCategory, string>; OrganizationStatus: Record<S.OrganizationStatus, string>; PasswordTokenPurpose: Record<S.PasswordTokenPurpose, string>; PaymentMethod: Record<S.PaymentMethod, string>; Permission: Record<S.Permission, string>; PickupPersonKind: Record<S.PickupPersonKind, string>; PlatformRole: Record<S.PlatformRole, string>; PollKind: Record<S.PollKind, string>; PreRegistrationStatus: Record<S.PreRegistrationStatus, string>; Role: Record<S.Role, string>; StaffAccessAction: Record<S.StaffAccessAction, string>; SyncOpStatus: Record<S.SyncOpStatus, string>; TemplateCategory: Record<S.TemplateCategory, string>; VaccinationStatus: Record<S.VaccinationStatus, string> };
