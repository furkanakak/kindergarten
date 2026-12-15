import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { PasswordMailNotice } from "./password-mail-notice";

describe("platformun şifre bağlantısı bildirimi", () => {
  it("bağlantının e-postayla gittiğini söyler, bağlantıyı ya da kopyala düğmesini göstermez", () => {
    render(
      <PasswordMailNotice
        mail={{ sentTo: "m***@papatya.test", expiresAt: "2026-12-16T09:00:00Z" }}
        recipient="Papatya Çocuk Evi yöneticisi"
        timeZone="Europe/Istanbul"
      />,
    );
    const status = screen.getByRole("status");
    expect(status).toHaveTextContent("Papatya Çocuk Evi yöneticisi için şifre bağlantısı m***@papatya.test adresine e-postayla gönderildi");
    expect(status.textContent).not.toMatch(/\/sifre\/|https?:/);
    expect(screen.queryByRole("button")).not.toBeInTheDocument();
  });
});
