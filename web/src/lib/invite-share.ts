/**
 * Davet linkini paylaşma: veliye gidecek kısa metin ve WhatsApp bağlantısı. Link tek kullanımlıktır. SMS kanalı açıksa
 * veli kendi numarasına gelen kodla bağlanır; kapalıysa link tek başına yeter (panel bunu davetin yanında belirtir).
 */
export function inviteMessage(organizationName: string, childName: string, link: string): string {
  return `${organizationName}: ${childName} için veli davetiniz. Uygulamayı açmak için: ${link}`;
}

/** "+905321112233" → "https://wa.me/905321112233?text=..." (numara yoksa kişi seçilerek gönderilir). */
export function whatsappUrl(phone: string | null | undefined, text: string): string {
  const digits = (phone ?? "").replace(/\D/g, "");
  return `https://wa.me/${digits}?text=${encodeURIComponent(text)}`;
}
