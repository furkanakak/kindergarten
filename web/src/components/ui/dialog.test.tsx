import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { ConfirmDialog } from "./dialog";

describe("ConfirmDialog", () => {
  it("kapalıyken hiçbir şey çizmez", () => {
    render(<ConfirmDialog open={false} title="Silinsin mi?" confirmLabel="Sil" onConfirm={vi.fn()} onClose={vi.fn()} />);
    expect(screen.queryByRole("alertdialog")).not.toBeInTheDocument();
  });

  it("başlık, açıklama ve ek alanla ortada açılır; onay ve vazgeç çalışır", async () => {
    const onConfirm = vi.fn();
    const onClose = vi.fn();
    render(
      <ConfirmDialog open danger title="Sistemden çıkarılsın mı?" message="Ayşe oturumdan düşer." confirmLabel="Sistemden çıkar" onConfirm={onConfirm} onClose={onClose}>
        <input aria-label="Gerekçe" />
      </ConfirmDialog>,
    );
    const dialog = screen.getByRole("alertdialog", { name: "Sistemden çıkarılsın mı?" });
    expect(dialog).toHaveAccessibleDescription("Ayşe oturumdan düşer.");
    expect(screen.getByLabelText("Gerekçe")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Sistemden çıkar" }));
    expect(onConfirm).toHaveBeenCalledOnce();
    await userEvent.click(screen.getByRole("button", { name: "Vazgeç" }));
    await userEvent.keyboard("{Escape}");
    expect(onClose).toHaveBeenCalledTimes(2);
  });

  it("işlem sürerken arka plana dokunmak kapatmaz", async () => {
    const onClose = vi.fn();
    render(<ConfirmDialog open busy title="Bekleyin" confirmLabel="Tamam" onConfirm={vi.fn()} onClose={onClose} />);
    await userEvent.click(screen.getByTestId("dialog-backdrop"));
    expect(onClose).not.toHaveBeenCalled();
  });
});
