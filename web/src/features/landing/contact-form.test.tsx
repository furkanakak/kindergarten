import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api/client";
import { ContactForm, prepareContact } from "./contact-form";

vi.mock("next/link", () => ({ default: ({ href, children }: { href: string; children: React.ReactNode }) => <a href={href}>{children}</a> }));

const blank = { name: "", organizationName: "", phone: "", email: "", message: "" };

async function fill(fields: Partial<Record<"Adınız" | "Kurum adı" | "Telefon" | "E-posta" | "Mesajınız", string>>) {
  for (const [label, value] of Object.entries(fields)) await userEvent.type(screen.getByLabelText(label), value!);
}

describe("prepareContact", () => {
  it("ad, mesaj ve telefon ya da e-posta ister", () => {
    expect(prepareContact(blank)).toEqual({ error: "Adınızı yazın." });
    expect(prepareContact({ ...blank, name: "Ayşe" })).toEqual({ error: "Mesajınızı yazın." });
    expect(prepareContact({ ...blank, name: "Ayşe", message: "Merhaba" })).toEqual({ error: "Size dönebilmemiz için telefon ya da e-posta yazın." });
    expect(prepareContact({ ...blank, name: "Ayşe", message: "Merhaba", phone: "abc" })).toEqual({ error: "Geçerli bir telefon numarası yazın." });
    expect(prepareContact({ ...blank, name: "Ayşe", message: "Merhaba", email: "olmaz" })).toEqual({ error: "Geçerli bir e-posta adresi yazın." });
  });

  it("boşlukları kırpar, boş isteğe bağlı alanları göndermez", () => {
    expect(prepareContact({ name: " Ayşe ", organizationName: " ", phone: "0532 111 22 33", email: "", message: " Merhaba " })).toEqual({
      request: { name: "Ayşe", phone: "0532 111 22 33", message: "Merhaba" },
    });
  });
});

describe("ContactForm", () => {
  it("geçerli formu gönderir, gönderirken düğmeyi kapatır ve başarıyı okutur", async () => {
    let release: () => void = () => {};
    const send = vi.fn(() => new Promise<void>((resolve) => (release = resolve)));
    render(<ContactForm send={send} />);
    await fill({ Adınız: "Ayşe Demir", "Kurum adı": "Papatya Kreşi", "E-posta": "ayse@ornek.test", Mesajınız: "Bilgi almak istiyoruz." });
    await userEvent.click(screen.getByRole("button", { name: "Gönder" }));

    expect(send).toHaveBeenCalledWith({ name: "Ayşe Demir", organizationName: "Papatya Kreşi", email: "ayse@ornek.test", message: "Bilgi almak istiyoruz." });
    expect(screen.getByRole("button", { name: "Gönderiliyor…" })).toBeDisabled();
    release();
    expect(await screen.findByText(/talebiniz bize ulaştı/)).toBeInTheDocument();
    expect(screen.getByRole("status")).toHaveAttribute("aria-live", "polite");
    expect(screen.getByLabelText("Adınız")).toHaveValue("");
  });

  it("eksik formda göndermez, hatayı gösterir", async () => {
    const send = vi.fn();
    render(<ContactForm send={send} />);
    await fill({ Adınız: "Ayşe", Mesajınız: "Merhaba" });
    await userEvent.click(screen.getByRole("button", { name: "Gönder" }));
    expect(send).not.toHaveBeenCalled();
    expect(screen.getByRole("status")).toHaveTextContent("telefon ya da e-posta");
  });

  it("sunucu hatasını (ör. istek sınırı) gösterir ve yazılanı korur", async () => {
    const send = vi.fn().mockRejectedValue(new ApiError(429, "rate_limited", "Kısa sürede çok fazla talep gönderildi."));
    render(<ContactForm send={send} />);
    await fill({ Adınız: "Ayşe", Telefon: "0532 111 22 33", Mesajınız: "Merhaba" });
    await userEvent.click(screen.getByRole("button", { name: "Gönder" }));
    expect(await screen.findByText("Kısa sürede çok fazla talep gönderildi.")).toBeInTheDocument();
    expect(screen.getByLabelText("Adınız")).toHaveValue("Ayşe");
    expect(screen.getByRole("button", { name: "Gönder" })).toBeEnabled();
  });

  it("tuzak alanı doluysa göndermez (bot)", async () => {
    const send = vi.fn();
    const { container } = render(<ContactForm send={send} />);
    await fill({ Adınız: "Bot", "E-posta": "bot@ornek.test", Mesajınız: "spam" });
    await userEvent.type(container.querySelector<HTMLInputElement>('input[name="website"]')!, "http://spam.test");
    await userEvent.click(screen.getByRole("button", { name: "Gönder" }));
    expect(send).not.toHaveBeenCalled();
  });

  it("KVKK notu aydınlatma metnine bağlanır", () => {
    render(<ContactForm send={vi.fn()} />);
    expect(screen.getByRole("link", { name: "KVKK aydınlatma metnini" })).toHaveAttribute("href", "/yasal#kvkk");
    // Ekran okuyucu formun açıklamasını (aria-describedby) eksiksiz cümleler olarak okur.
    const note = screen.getByText(/yalnızca talebinize dönüş yapmak için işlenir\./);
    expect(note.textContent).toBe("Bu formdaki bilgiler yalnızca talebinize dönüş yapmak için işlenir. Ayrıntılar için KVKK aydınlatma metnini okuyabilirsiniz.");
  });
});
