/**
 * Davet linkini paylaşma: veliye gidecek kısa metin ve WhatsApp bağlantısı. Link tek kullanımlıktır. SMS kanalı açıksa
 * veli kendi numarasına gelen kodla bağlanır; kapalıysa link tek başına yeter (panel bunu davetin yanında belirtir).
 */
export function inviteMessage(organizationName: string, childNames: string, link: string): string {
  return `${organizationName}: ${childNames} için veli davetiniz. Uygulamayı açmak için: ${link}`;
}

/** Davetin kapsadığı çocuklar: "Defne (Anne)", "Defne (Anne) ve Can (Anne)", "A (Anne), B (Anne) ve C (Anne)". */
export function invitedChildren(children: readonly { firstName: string; relation: string }[]): string {
  const parts = children.map((c) => `${c.firstName} (${c.relation})`);
  return parts.length <= 1 ? (parts[0] ?? "") : `${parts.slice(0, -1).join(", ")} ve ${parts[parts.length - 1]}`;
}

/** Paylaşım metni için yalnızca adlar: "Defne ve Can". */
export function childFirstNames(children: readonly { firstName: string }[]): string {
  const names = children.map((c) => c.firstName);
  return names.length <= 1 ? (names[0] ?? "") : `${names.slice(0, -1).join(", ")} ve ${names[names.length - 1]}`;
}

/** "+905321112233" → "https://wa.me/905321112233?text=..." (numara yoksa kişi seçilerek gönderilir). */
export function whatsappUrl(phone: string | null | undefined, text: string): string {
  const digits = (phone ?? "").replace(/\D/g, "");
  return `https://wa.me/${digits}?text=${encodeURIComponent(text)}`;
}
