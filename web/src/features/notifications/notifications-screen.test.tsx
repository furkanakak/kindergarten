import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { NotificationDto } from "@/api/schema";
import type { Viewer } from "@/lib/access";
import { renderWithQuery } from "@/test/render";
import { NotificationsScreen } from "./notifications-screen";

const push = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ push, replace: vi.fn() }) }));

const guardian: Viewer = { role: "GUARDIAN", permissions: [], features: ["ANNOUNCEMENTS", "POLLS"] };
vi.mock("@/components/app/session-context", () => ({ useSession: () => ({ timeZone: "Europe/Istanbul", viewer: guardian }) }));

// Ağ katmanı: yalnızca `api` sahte, `unwrap` ve `ApiError` gerçek (hata dönüşümü de test edilmiş olur).
const http = vi.hoisted(() => ({ GET: vi.fn(), POST: vi.fn() }));
vi.mock("@/lib/api/client", async (original) => ({ ...(await original<typeof import("@/lib/api/client")>()), api: http }));

const ok = <T,>(data: T) => Promise.resolve({ data, response: new Response(null, { status: 200 }) });
const fail = (status: number, code: string, message: string) =>
  Promise.resolve({ error: { code, message }, response: new Response(null, { status }) });

const items: NotificationDto[] = [
  { id: "n1", type: "announcement", title: "Yeni duyuru", body: "Yarın gezi var", createdAt: "2026-12-14T08:00:00Z" },
  { id: "n2", type: "unknown_type", title: "Eski bildirim", body: "Okundu", createdAt: "2026-12-13T08:00:00Z", readAt: "2026-12-13T09:00:00Z" },
];

describe("NotificationsScreen", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    http.POST.mockImplementation(() => ok({ ok: true }));
  });

  it("bildirimleri listeler, okunmamışı işaretler", async () => {
    http.GET.mockImplementation(() => ok(items));
    renderWithQuery(<NotificationsScreen />);

    const unread = await screen.findByRole("button", { name: /Yeni duyuru/ });
    expect(within(unread).getByText("Okunmadı")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Eski bildirim/ })).toBeDisabled(); // okunmuş ve gidecek ekranı yok
    expect(screen.getByRole("button", { name: "Tümünü okundu yap" })).toBeInTheDocument();
    expect(http.GET).toHaveBeenCalledWith("/api/notifications");
  });

  it("okunmamış bildirime tıklayınca okundu işaretler ve ilgili ekrana gider", async () => {
    http.GET.mockImplementation(() => ok(items));
    renderWithQuery(<NotificationsScreen />);

    await userEvent.click(await screen.findByRole("button", { name: /Yeni duyuru/ }));

    expect(push).toHaveBeenCalledWith("/duyurular");
    await waitFor(() => expect(http.POST).toHaveBeenCalledWith("/api/notifications/read", { body: { ids: ["n1"] } }));
  });

  it("tümünü okundu yapar", async () => {
    http.GET.mockImplementation(() => ok(items));
    renderWithQuery(<NotificationsScreen />);

    await userEvent.click(await screen.findByRole("button", { name: "Tümünü okundu yap" }));

    await waitFor(() => expect(http.POST).toHaveBeenCalledWith("/api/notifications/read", { body: { all: true } }));
  });

  it("Okunmamış çipi yalnızca okunmamışları gösterir", async () => {
    http.GET.mockImplementation(() => ok(items));
    renderWithQuery(<NotificationsScreen />);
    await screen.findByText("Eski bildirim");

    await userEvent.click(screen.getByRole("button", { name: "Okunmamış" }));

    expect(screen.getByRole("button", { name: "Okunmamış" })).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByText("Yeni duyuru")).toBeInTheDocument();
    expect(screen.queryByText("Eski bildirim")).not.toBeInTheDocument();
  });

  it("hepsi okunmuşsa toplu düğme görünmez", async () => {
    http.GET.mockImplementation(() => ok([items[1]]));
    renderWithQuery(<NotificationsScreen />);
    await screen.findByText("Eski bildirim");
    expect(screen.queryByRole("button", { name: "Tümünü okundu yap" })).not.toBeInTheDocument();
  });

  it("boş listede bilgi verir", async () => {
    http.GET.mockImplementation(() => ok([]));
    renderWithQuery(<NotificationsScreen />);
    expect(await screen.findByText("Bildirim yok.")).toBeInTheDocument();
  });

  it("yükleme hatasında mesajı gösterir ve yeniden dener", async () => {
    http.GET.mockImplementationOnce(() => fail(500, "internal", "Sunucu hatası")).mockImplementation(() => ok([]));
    renderWithQuery(<NotificationsScreen />);

    expect(await screen.findByRole("alert")).toHaveTextContent("Sunucu hatası");
    await userEvent.click(screen.getByRole("button", { name: "Yeniden dene" }));
    expect(await screen.findByText("Bildirim yok.")).toBeInTheDocument();
  });
});
