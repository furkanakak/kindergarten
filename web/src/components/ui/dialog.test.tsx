import { act, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { ConfirmDialog } from "./dialog";
import { Sheet } from "./sheet";

describe("ortadaki onay penceresi", () => {
  it("açıkken başlığı, açıklamayı ve iki düğmeyi gösterir; onay ve vazgeç çağrılır", async () => {
    const onConfirm = vi.fn();
    const onClose = vi.fn();
    render(<ConfirmDialog open title="Kayıt silinsin mi?" message="KKK kaydı silinecek." confirmLabel="Sil" danger onConfirm={onConfirm} onClose={onClose} />);
    const dialog = screen.getByRole("alertdialog", { name: "Kayıt silinsin mi?" });
    expect(dialog).toHaveTextContent("KKK kaydı silinecek.");
    await userEvent.click(screen.getByRole("button", { name: "Sil" }));
    expect(onConfirm).toHaveBeenCalledTimes(1);
    await userEvent.click(screen.getByRole("button", { name: "Vazgeç" }));
    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it("Esc ile kapanır", async () => {
    const onClose = vi.fn();
    render(<ConfirmDialog open title="Emin misiniz?" confirmLabel="Evet" onConfirm={() => {}} onClose={onClose} />);
    await userEvent.keyboard("{Escape}");
    expect(onClose).toHaveBeenCalled();
  });

  it("kapalıyken erişilebilir ağaçta görünmez", () => {
    render(<ConfirmDialog open={false} title="Kayıt silinsin mi?" confirmLabel="Sil" onConfirm={() => {}} onClose={() => {}} />);
    expect(screen.queryByRole("alertdialog")).not.toBeInTheDocument();
  });
});

describe("alt sayfa kapanırken", () => {
  it("içerik çıkış animasyonu bitene kadar kalır, sonra kaldırılır (boşalıp titremez)", () => {
    vi.useFakeTimers();
    const { rerender } = render(
      <Sheet open onClose={() => {}} title="Aşı kaydı">
        <p>form içeriği</p>
      </Sheet>,
    );
    expect(screen.getByText("form içeriği")).toBeInTheDocument();
    // Çağıran kapanışta içeriği hemen boşaltsa bile (ör. `{editing && <Form/>}`) son içerik görünür kalır.
    rerender(
      <Sheet open={false} onClose={() => {}} title={undefined}>
        {null}
      </Sheet>,
    );
    expect(screen.getByText("form içeriği", { selector: "p" })).toBeInTheDocument();
    expect(screen.getByText("Aşı kaydı")).toBeInTheDocument();
    act(() => vi.advanceTimersByTime(600));
    expect(screen.queryByText("form içeriği")).not.toBeInTheDocument();
    vi.useRealTimers();
  });
});
