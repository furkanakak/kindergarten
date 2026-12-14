import { authenticateVia } from "@/server/auth-handler";

/** Şifre belirleme / sıfırlama linkiyle yeni şifre: başarılıysa kurum oturumu açılır. */
export const POST = authenticateVia("/api/auth/password-tokens/complete");
