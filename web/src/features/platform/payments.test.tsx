import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { PlatformOrganizationDetailDto, PlatformOrganizationDto, PlatformPaymentDto } from "@/api/schema";
import { renderWithQuery } from "@/test/render";
import { OrganizationDetailScreen } from "./organization-detail";
import { OrganizationsScreen } from "./organizations";
import { PaymentsScreen } from "./payments";

vi.mock("next/navigation", () => ({ useParams: () => ({ id: "o1" }), useRouter: () => ({ push: vi.fn(), replace: vi.fn() }) }));

// Platform oturumu: finans ve yönetici gibi her şeyi görebilen bir kullanıcı.
vi.mock("./platform-shell", async (original) => ({
  ...(await original<typeof import("./platform-shell")>()),
  usePlatformSession: () => ({ user: { id: "u1", displayName: "Deniz", email: "p@kres.test", role: "ADMIN" }, can: () => true }),
}));

const http = vi.hoisted(() => ({ GET: vi.fn(), POST: vi.fn(), PUT: vi.fn() }));
vi.mock("@/lib/api/client", async (original) => ({ ...(await original<typeof import("@/lib/api/client")>()), api: http }));

const ok = <T,>(data: T) => Promise.resolve({ data, response: new Response(null, { status: 200 }) });

const usage = { participants: 10, activeGuardians30d: 5, guardians: 8, staff: 3, storageBytes: 0 };
const papatya: PlatformOrganizationDto = {
  id: "o1", name: "Papatya", status: "ACTIVE", createdAt: "2026-06-01T08:00:00Z", usage,
  billingPeriod: "MONTHLY", billingStartsOn: "2026-06-01", unpaidPeriods: 2, planName: "Tam",
};
const lale: PlatformOrganizationDto = {
  id: "o2", name: "Lale", status: "TRIAL", trialEndsAt: "2026-12-24", createdAt: "2026-12-10T08:00:00Z", usage,
  billingPeriod: "YEARLY", billingStartsOn: "2026-12-25", unpaidPeriods: 0,
};

const payments: PlatformPaymentDto[] = [
  { id: "p3", organizationId: "o2", organizationName: "Lale", organizationStatus: "TRIAL", billingPeriod: "YEARLY", periodStart: "2026-12-25", periodEnd: "2027-12-24", amountKurus: 1_800_000, status: "UNPAID", upcoming: true },
  { id: "p2", organizationId: "o1", organizationName: "Papatya", organizationStatus: "ACTIVE", billingPeriod: "MONTHLY", periodStart: "2026-12-01", periodEnd: "2026-12-31", amountKurus: 450_000, status: "UNPAID", upcoming: false },
  { id: "p1", organizationId: "o1", organizationName: "Papatya", organizationStatus: "ACTIVE", billingPeriod: "MONTHLY", periodStart: "2026-11-01", periodEnd: "2026-11-30", amountKurus: 450_000, status: "PAID", paidAt: "2026-11-05T09:00:00Z", markedByName: "Okan Er", note: "EFT", upcoming: false },
];

function serve(list: PlatformPaymentDto[] = payments) {
  http.GET.mockImplementation((path: string) => {
    if (path === "/api/platform/payments") return ok(list);
    if (path === "/api/platform/organizations") return ok([lale, papatya]);
    if (path === "/api/platform/plans") return ok([]);
    if (path === "/api/platform/organizations/{organizationId}") {
      const detail: PlatformOrganizationDetailDto = { organization: papatya, entitledFeatures: [], enabledFeatures: [], overrides: [], notes: [], admins: [] };
      return ok(detail);
    }
    throw new Error(`beklenmeyen istek: ${path}`);
  });
}

describe("PaymentsScreen", () => {
  beforeEach(() => vi.clearAllMocks());

  it("dönemleri, özeti ve denemedeki kurumu gösterir", async () => {
    serve();
    renderWithQuery(<PaymentsScreen />);

    expect(await screen.findByText("Aralık 2026")).toBeInTheDocument();
    expect(screen.getByText("Kasım 2026")).toBeInTheDocument();
    expect(screen.getByText("Aralık 2026 – Aralık 2027 (yıllık)")).toBeInTheDocument();
    expect(screen.getByText(/Deneme · dönem 25 Aralık 2026'te başlar/)).toBeInTheDocument();
    expect(screen.getByLabelText("Özet")).toHaveTextContent("1 ödenmemiş · 1 ödendi · 1 dönem henüz başlamadı");
    expect(screen.queryByText(/fatura/i)).not.toBeInTheDocument();
  });

  it("ödendi / ödenmedi işaretler ve süzgeçleri sunucuya iletir", async () => {
    serve();
    http.POST.mockImplementation(() => ok({ ...payments[1], status: "PAID" }));
    renderWithQuery(<PaymentsScreen />);

    await userEvent.click(await screen.findByRole("button", { name: "Aralık 2026: Ödendi işaretle" }));
    await waitFor(() =>
      expect(http.POST).toHaveBeenCalledWith("/api/platform/payments/{paymentId}/status", { params: { path: { paymentId: "p2" } }, body: { paid: true } }),
    );
    await userEvent.click(screen.getByRole("button", { name: "Kasım 2026: Ödenmedi yap" }));
    await waitFor(() =>
      expect(http.POST).toHaveBeenCalledWith("/api/platform/payments/{paymentId}/status", { params: { path: { paymentId: "p1" } }, body: { paid: false } }),
    );

    await userEvent.click(within(screen.getByRole("group", { name: "Duruma göre süz" })).getByRole("button", { name: "Ödenmedi" }));
    await userEvent.selectOptions(screen.getByLabelText("Kurum"), "o1");
    await waitFor(() =>
      expect(http.GET).toHaveBeenCalledWith("/api/platform/payments", { params: { query: { status: "UNPAID", organizationId: "o1" } } }),
    );
  });
});

describe("Ücretlendirme dönemi", () => {
  beforeEach(() => vi.clearAllMocks());

  it("kurum açarken aylık / yıllık seçilir; listede ödenmemiş dönem görünür", async () => {
    serve();
    http.POST.mockImplementation(() => ok({ organization: lale, adminPasswordMail: { sentTo: "m***@yeni.test", expiresAt: "2026-12-20T00:00:00Z" } }));
    renderWithQuery(<OrganizationsScreen />);

    expect(await screen.findByText("2 ödenmemiş dönem")).toBeInTheDocument();
    expect(screen.queryByText(/fatura/i)).not.toBeInTheDocument();

    await userEvent.type(screen.getByLabelText("Kurum adı"), "Yeni Kreş");
    await userEvent.selectOptions(screen.getByLabelText(/^Ücretlendirme/), "YEARLY");
    await userEvent.type(screen.getByLabelText("Yöneticinin adı"), "Müdür");
    await userEvent.type(screen.getByLabelText(/^Yöneticinin e-postası/), "mudur@yeni.test");
    await userEvent.click(screen.getByRole("button", { name: "Kurumu aç" }));
    await waitFor(() => expect(http.POST).toHaveBeenCalled());
    expect(http.POST.mock.calls[0][0]).toBe("/api/platform/organizations");
    expect(http.POST.mock.calls[0][1].body).toMatchObject({ name: "Yeni Kreş", billingPeriod: "YEARLY", trialDays: 14 });
  });

  it("kurum ayrıntısında dönem değiştirilir ve ödeme dönemleri listelenir", async () => {
    serve(payments.filter((p) => p.organizationId === "o1"));
    http.PUT.mockImplementation(() => ok({ ...papatya, billingPeriod: "YEARLY" }));
    renderWithQuery(<OrganizationDetailScreen />);

    const select = await screen.findByLabelText(/^Ücretlendirme/);
    expect(select).toHaveValue("MONTHLY");
    expect(await screen.findByText("Ödeme dönemleri")).toBeInTheDocument();
    expect(await screen.findByText("Kasım 2026")).toBeInTheDocument();

    await userEvent.selectOptions(select, "YEARLY");
    const form = select.closest("form");
    if (!form) throw new Error("form yok");
    await userEvent.click(within(form).getByRole("button", { name: "Kaydet" }));
    await waitFor(() => expect(http.PUT).toHaveBeenCalled());
    expect(http.PUT.mock.calls[0][1].body).toMatchObject({ billingPeriod: "YEARLY", name: "Papatya", status: "ACTIVE" });
  });
});
