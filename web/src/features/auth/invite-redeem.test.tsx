import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { InvitePreviewResponse } from "@/api/schema";
import { renderWithQuery } from "@/test/render";
import { InviteRedeem } from "./invite-redeem";

const replace = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ replace, push: vi.fn() }), useParams: () => ({ code: "ABC123" }) }));

const session = vi.hoisted(() => ({ redeemInvite: vi.fn() }));
vi.mock("@/lib/api/session", () => session);

const http = vi.hoisted(() => ({ GET: vi.fn(), POST: vi.fn() }));
vi.mock("@/lib/api/client", async (original) => ({ ...(await original<typeof import("@/lib/api/client")>()), api: http }));

const ok = <T,>(data: T) => Promise.resolve({ data, response: new Response(null, { status: 200 }) });
const fail = (status: number, code: string, message: string) =>
  Promise.resolve({ error: { code, message }, response: new Response(null, { status }) });

const preview: InvitePreviewResponse = {
  organizationName: "Papatya Çocuk Evi",
  children: [
    { firstName: "Defne", relation: "Anne" },
    { firstName: "Can", relation: "Anne" },
  ],
  expiresAt: "2027-01-01T00:00:00Z",
};

/** Davet önizlemesi ve meta (şifre kuralı) yanıtları. */
function serve(invite: InvitePreviewResponse | null) {
  http.GET.mockImplementation((path: string) => {
    if (path === "/api/meta") return ok({ passwordMinLength: 10 });
    if (path === "/api/auth/invites/{code}") return invite ? ok(invite) : fail(404, "not_found", "Davet bulunamadı ya da süresi doldu");
    throw new Error(`beklenmeyen istek: ${path}`);
  });
}

async function fillForm(password = "uzunsifre12", repeat = password) {
  await userEvent.type(screen.getByLabelText("Adınız soyadınız"), " Ayşe Yılmaz ");
  await userEvent.type(screen.getByLabelText("E-posta"), "ayse@example.com");
  await userEvent.type(screen.getByLabelText("Şifre"), password);
  await userEvent.type(screen.getByLabelText("Şifre (tekrar)"), repeat);
}

describe("InviteRedeem", () => {
  beforeEach(() => vi.clearAllMocks());

  it("daveti ve kapsadığı çocukları gösterir, şifre kuralını sunucudan alır", async () => {
    serve(preview);
    renderWithQuery(<InviteRedeem />);

    expect(await screen.findByText("Papatya Çocuk Evi")).toBeInTheDocument();
    expect(screen.getByText("Defne (Anne) ve Can (Anne)")).toBeInTheDocument();
    expect(await screen.findByText("En az 10 karakter.")).toBeInTheDocument();
    expect(http.GET).toHaveBeenCalledWith("/api/auth/invites/{code}", { params: { path: { code: "ABC123" } } });
    expect(screen.queryByLabelText("Doğrulama kodu")).not.toBeInTheDocument();
  });

  it("geçersiz davette hata gösterir, form açılmaz", async () => {
    serve(null);
    renderWithQuery(<InviteRedeem />);
    expect(await screen.findByRole("alert")).toHaveTextContent("Davet bulunamadı ya da süresi doldu");
    expect(screen.queryByRole("button", { name: "Hesabımı aç" })).not.toBeInTheDocument();
  });

  it("şifreler uyuşmazsa uyarır ve göndermez", async () => {
    serve(preview);
    renderWithQuery(<InviteRedeem />);
    await screen.findByText("Papatya Çocuk Evi");

    await fillForm("uzunsifre12", "baskasifre12");

    expect(screen.getByText("Şifreler aynı değil.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Hesabımı aç" })).toBeDisabled();
  });

  it("hesabı açar, alanları kırpar ve ana sayfaya gider", async () => {
    serve(preview);
    session.redeemInvite.mockResolvedValue(undefined);
    renderWithQuery(<InviteRedeem />);
    await screen.findByText("Papatya Çocuk Evi");

    await fillForm();
    await userEvent.click(screen.getByRole("button", { name: "Hesabımı aç" }));

    await waitFor(() => expect(replace).toHaveBeenCalledWith("/"));
    expect(session.redeemInvite.mock.calls[0][0]).toEqual({
      code: "ABC123", displayName: "Ayşe Yılmaz", email: "ayse@example.com", password: "uzunsifre12", phoneCode: undefined,
    });
  });

  it("numaraya bağlı davette kod ister, yalnızca rakam alır ve kodu gönderir", async () => {
    serve({ ...preview, phoneVerification: true, maskedPhone: "+90 5•• ••• •• 33" });
    http.POST.mockImplementation(() => ok({ maskedPhone: "+90 5•• ••• •• 33", expiresAt: "2026-12-14T10:10:00Z" }));
    session.redeemInvite.mockResolvedValue(undefined);
    renderWithQuery(<InviteRedeem />);
    await screen.findByText("Papatya Çocuk Evi");

    await userEvent.click(screen.getByRole("button", { name: "Kod gönder" }));
    expect(await screen.findByText("Kod +90 5•• ••• •• 33 numarasına gönderildi.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Yeniden gönder" })).toBeInTheDocument();
    expect(http.POST).toHaveBeenCalledWith("/api/auth/invites/{code}/phone-code", { params: { path: { code: "ABC123" } }, body: {} });

    await userEvent.type(screen.getByLabelText("Doğrulama kodu"), "12a3-456");
    expect(screen.getByLabelText("Doğrulama kodu")).toHaveValue("123456");

    await fillForm();
    await userEvent.click(screen.getByRole("button", { name: "Hesabımı aç" }));
    await waitFor(() => expect(session.redeemInvite).toHaveBeenCalled());
    expect(session.redeemInvite.mock.calls[0][0].phoneCode).toBe("123456");
  });
});
