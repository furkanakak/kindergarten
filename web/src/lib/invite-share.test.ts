import { describe, expect, it } from "vitest";
import { childFirstNames, invitedChildren, inviteMessage, whatsappUrl } from "./invite-share";

describe("davet paylaşımı", () => {
  it("WhatsApp bağlantısı numarayı ve metni taşır", () => {
    const text = inviteMessage("Papatya", "Defne", "https://ornek.test/davet/ABCD2345");
    expect(text).toContain("https://ornek.test/davet/ABCD2345");
    expect(whatsappUrl("+90 532 111 22 33", text)).toBe(`https://wa.me/905321112233?text=${encodeURIComponent(text)}`);
  });

  it("numara yoksa kişi WhatsApp'ta seçilir", () => {
    expect(whatsappUrl(null, "x")).toBe("https://wa.me/?text=x");
  });
});

describe("invitedChildren", () => {
  it("davetin kapsadığı çocukları yakınlıkla sıralar", () => {
    expect(invitedChildren([{ firstName: "Defne", relation: "Anne" }])).toBe("Defne (Anne)");
    expect(
      invitedChildren([
        { firstName: "Defne", relation: "Anne" },
        { firstName: "Can", relation: "Anne" },
        { firstName: "Ela", relation: "Anne" },
      ]),
    ).toBe("Defne (Anne), Can (Anne) ve Ela (Anne)");
    expect(childFirstNames([{ firstName: "Defne" }, { firstName: "Can" }])).toBe("Defne ve Can");
  });
});
