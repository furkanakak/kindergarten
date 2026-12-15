import { enumLabels } from "@/api/labels.generated";

/*
 * Sözleşmedeki enum değerlerinin Türkçe karşılıkları. Kaynak sunucudur (shared/.../model enum'larının `title` alanı);
 * `npm run api:generate` bunları x-enum-labels'tan üretir. Burada yalnızca kısa adlar verilir, kopya metin yoktur.
 */

export const featureLabel = enumLabels.Feature;
export const permissionLabel = enumLabels.Permission;
export const roleLabel = enumLabels.Role;
export const attendanceLabel = enumLabels.AttendanceStatus;
export const mealLabel = enumLabels.MealAmount;
export const moodLabel = enumLabels.Mood;
export const handoverLabel = enumLabels.HandoverType;
export const feeStatusLabel = enumLabels.FeeStatus;
export const legalKindLabel = enumLabels.LegalDocumentKind;
export const consentPurposeLabel = enumLabels.ConsentPurpose;
export const vaccinationStatusLabel = enumLabels.VaccinationStatus;
export const organizationStatusLabel = enumLabels.OrganizationStatus;
export const deletionModeLabel = enumLabels.DeletionMode;
export const platformPaymentStatusLabel = enumLabels.PlatformPaymentStatus;
export const billingPeriodLabel = enumLabels.BillingPeriod;
export const platformRoleLabel = enumLabels.PlatformRole;
export const staffAccessActionLabel = enumLabels.StaffAccessAction;
export const contactRequestStatusLabel = enumLabels.ContactRequestStatus;
