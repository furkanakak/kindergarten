import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { PlatformMessageDto, PlatformThreadDetailDto, PlatformThreadDto } from "@/api/schema";
import { addDays, formatTime, todayIn } from "@/lib/format";
import { renderWithQuery } from "@/test/render";
import { NewMessage, PlatformMessageList, PlatformMessagesScreen } from "./messages";

// Ağ katmanı: yalnızca `api` sahte, `unwrap` ve `ApiError` gerçek.
const http = vi.hoisted(() => ({ GET: vi.fn(), POST: vi.fn() }));
vi.mock("@/lib/api/client", async (original) => ({ ...(await original<typeof import("@/lib/api/client")>()), api: http }));

const ok = <T,>(data: T) => Promise.resolve({ data, response: new Response(null, { status: 200 }) });

const ZONE = "Europe/Istanbul";
const today = todayIn(ZONE);
const yesterday = addDays(today, -1);
/** İstanbul saatiyle (UTC+3) o günün saati. */
const at = (day: string, hhmm: string) => new Date(`${day}T${hhmm}:00+03:00`).toISOString();

const thread: PlatformThreadDto = {
  id: "t1",
  organizationId: "o1",
  organizationName: "Papatya Çocuk Evi",
  recipientId: "u1",
  recipientName: "Selin Aydın",
  recipientEmail: "mudur@papatya.test",
  recipientActive: true,
  lastMessage: "Teşekkürler, hazırız.",
  lastMessageAt: at(today, "09:15"),
  lastFromPlatform: false,
  unreadCount: 2,
};

const messages: PlatformMessageDto[] = [
  { id: "m1", threadId: "t1", fromPlatform: true, senderName: "Deniz Kaya", body: "Yeni sürüm yarın yayında.", createdAt: at(yesterday, "10:05"), seenAt: at(today, "08:00") },
  { id: "m2", threadId: "t1", fromPlatform: false, senderName: "Selin Aydın", body: "Teşekkürler, hazırız.", createdAt: at(today, "09:15"), seenAt: at(today, "09:20") },
  { id: "m3", threadId: "t1", fromPlatform: true, senderName: "Deniz Kaya", body: "Harika.", createdAt: at(today, "09:30") },
];

describe("PlatformMessageList", () => {
  it("gün ayracı, balon saatleri ve gönderildi / görüldü işaretleri", () => {
    renderWithQuery(<PlatformMessageList messages={messages} />);

    expect(screen.getByText("Dün")).toBeInTheDocument();
    expect(screen.getByText("Bugün")).toBeInTheDocument();
    expect(screen.getByText(formatTime(messages[0].createdAt, ZONE))).toBeInTheDocument();
    expect(screen.getByText(formatTime(messages[2].createdAt, ZONE))).toBeInTheDocument();
    // Platform mesajları: ilki görüldü (çift tik), sonuncusu yalnız gönderildi. Yöneticinin mesajında işaret yok.
    expect(screen.getByRole("img", { name: `Görüldü ${formatTime(messages[0].seenAt!, ZONE)}` })).toHaveTextContent("✓✓");
    expect(screen.getByRole("img", { name: "Gönderildi" })).toHaveTextContent("✓");
    expect(screen.getAllByRole("img")).toHaveLength(2);
    // Son platform mesajı görülmedi: altında "Görüldü" satırı yok.
    expect(screen.queryByText(/^Görüldü \d/)).not.toBeInTheDocument();
  });

  it("son platform mesajı görüldüyse altında görülme saati", () => {
    const seen = [...messages.slice(0, 2), { ...messages[2], seenAt: at(today, "09:41") }];
    renderWithQuery(<PlatformMessageList messages={seen} />);
    expect(screen.getByText(`Görüldü ${formatTime(at(today, "09:41"), ZONE)}`)).toBeInTheDocument();
  });
});

describe("NewMessage", () => {
  beforeEach(() => vi.clearAllMocks());

  it("kurum seç → birden çok yönetici seç → yaz → gönder", async () => {
    http.GET.mockImplementation((path: string) =>
      path === "/api/platform/organizations"
        ? ok([{ id: "o1", name: "Papatya Çocuk Evi" }])
        : ok([
            { id: "u1", displayName: "Selin Aydın", email: "mudur@papatya.test" },
            { id: "u2", displayName: "İkinci Müdür", email: null },
          ]),
    );
    http.POST.mockImplementation(() => ok([thread, { ...thread, id: "t2", recipientId: "u2" }]));
    const onSent = vi.fn();
    renderWithQuery(<NewMessage onSent={onSent} onCancel={() => {}} />);

    const send = screen.getByRole("button", { name: /Gönder/ });
    expect(send).toBeDisabled();
    await userEvent.selectOptions(screen.getByLabelText("Kurum"), await screen.findByRole("option", { name: "Papatya Çocuk Evi" }));
    await userEvent.click(await screen.findByRole("checkbox", { name: /Selin Aydın/ }));
    await userEvent.click(screen.getByRole("checkbox", { name: /İkinci Müdür/ }));
    await userEvent.type(screen.getByLabelText("Mesaj"), "Bakım duyurusu değil, soru: yarın uygun musunuz?");
    expect(screen.getByRole("button", { name: "Gönder (2 yönetici)" })).toBeEnabled();
    await userEvent.click(screen.getByRole("button", { name: "Gönder (2 yönetici)" }));

    await waitFor(() =>
      expect(http.POST).toHaveBeenCalledWith("/api/platform/threads", {
        body: { organizationId: "o1", recipientIds: ["u1", "u2"], body: "Bakım duyurusu değil, soru: yarın uygun musunuz?" },
      }),
    );
    expect(http.GET).toHaveBeenCalledWith("/api/platform/organizations/{organizationId}/message-recipients", { params: { path: { organizationId: "o1" } } });
    await waitFor(() => expect(onSent).toHaveBeenCalledWith([thread, { ...thread, id: "t2", recipientId: "u2" }]));
  });
});

describe("PlatformMessagesScreen", () => {
  beforeEach(() => vi.clearAllMocks());

  it("konuşma listesi okunmamışı gösterir; açınca geçmiş ve cevap", async () => {
    const detail: PlatformThreadDetailDto = { thread: { ...thread, unreadCount: 0 }, messages };
    http.GET.mockImplementation((path: string) => (path === "/api/platform/threads" ? ok([thread]) : ok(detail)));
    http.POST.mockImplementation(() => ok({ ...messages[2], id: "m4", body: "Tamam" }));
    renderWithQuery(<PlatformMessagesScreen />);

    const row = await screen.findByRole("button", { name: /Selin Aydın · Papatya Çocuk Evi/ });
    expect(within(row).getByText("2")).toBeInTheDocument();
    await userEvent.click(row);

    expect(await screen.findByText("Yeni sürüm yarın yayında.")).toBeInTheDocument();
    expect(http.GET).toHaveBeenCalledWith("/api/platform/threads/{threadId}", { params: { path: { threadId: "t1" } } });
    await userEvent.type(screen.getByLabelText("Cevap"), "Tamam");
    await userEvent.click(screen.getByRole("button", { name: "Gönder" }));
    await waitFor(() =>
      expect(http.POST).toHaveBeenCalledWith("/api/platform/threads/{threadId}/messages", { params: { path: { threadId: "t1" } }, body: { body: "Tamam" } }),
    );
  });

  it("hesabı kapalı yöneticiye cevap alanı yok", async () => {
    const closed = { ...thread, recipientActive: false, unreadCount: 0 };
    http.GET.mockImplementation((path: string) => (path === "/api/platform/threads" ? ok([closed]) : ok({ thread: closed, messages })));
    renderWithQuery(<PlatformMessagesScreen />);
    await userEvent.click(await screen.findByRole("button", { name: /Selin Aydın/ }));
    expect(await screen.findByText(/cevap yazılamaz/)).toBeInTheDocument();
    expect(screen.queryByLabelText("Cevap")).not.toBeInTheDocument();
  });
});
