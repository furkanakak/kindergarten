import type { UseQueryResult } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api/client";
import { Empty, ErrorNotice, Loading, QueryView, SuccessNotice } from "./feedback";

/** QueryView yalnızca bu alanlara bakar; testte tam bir sorgu nesnesi kurmak gerekmez. */
function queryState<T>(state: Partial<UseQueryResult<T>>): UseQueryResult<T> {
  return { isPending: false, isError: false, data: undefined, error: null, refetch: vi.fn(), ...state } as unknown as UseQueryResult<T>;
}

describe("geri bildirim bileşenleri", () => {
  it("Loading bir durum bölgesidir ve etiketi gösterir", () => {
    render(<Loading label="Çocuklar yükleniyor…" />);
    expect(screen.getByRole("status")).toHaveTextContent("Çocuklar yükleniyor…");
  });

  it("ErrorNotice sunucunun Türkçe mesajını gösterir", () => {
    render(<ErrorNotice error={new ApiError(403, "forbidden", "Bu işlem için yetkiniz yok")} />);
    expect(screen.getByRole("alert")).toHaveTextContent("Bu işlem için yetkiniz yok");
    expect(screen.queryByRole("button")).not.toBeInTheDocument();
  });

  it("ErrorNotice bilinmeyen hatada iç ayrıntıyı göstermez", () => {
    render(<ErrorNotice error={new Error("TypeError: x is undefined")} />);
    expect(screen.getByRole("alert")).toHaveTextContent("Beklenmeyen bir hata oluştu.");
    expect(screen.getByRole("alert")).not.toHaveTextContent("TypeError");
  });

  it("ErrorNotice yeniden deneme düğmesi verildiyse çağırır", async () => {
    const onRetry = vi.fn();
    render(<ErrorNotice error={new Error()} onRetry={onRetry} />);
    await userEvent.click(screen.getByRole("button", { name: "Yeniden dene" }));
    expect(onRetry).toHaveBeenCalledTimes(1);
  });

  it("SuccessNotice ve Empty içeriği gösterir", () => {
    render(
      <>
        <SuccessNotice>Kaydedildi</SuccessNotice>
        <Empty>Henüz kayıt yok.</Empty>
      </>,
    );
    expect(screen.getByRole("status")).toHaveTextContent("Kaydedildi");
    expect(screen.getByText("Henüz kayıt yok.")).toBeInTheDocument();
  });

  describe("QueryView", () => {
    it("yüklenirken içerik çizilmez", () => {
      const children = vi.fn(() => <p>veri</p>);
      render(<QueryView query={queryState<string>({ isPending: true })}>{children}</QueryView>);
      expect(screen.getByRole("status")).toHaveTextContent("Yükleniyor…");
      expect(children).not.toHaveBeenCalled();
    });

    it("hata durumunda yeniden dener", async () => {
      const refetch = vi.fn();
      render(
        <QueryView query={queryState<string>({ isError: true, error: new ApiError(500, "x", "Sunucu hatası"), refetch })}>
          {() => <p>veri</p>}
        </QueryView>,
      );
      expect(screen.getByRole("alert")).toHaveTextContent("Sunucu hatası");
      await userEvent.click(screen.getByRole("button", { name: "Yeniden dene" }));
      expect(refetch).toHaveBeenCalledTimes(1);
    });

    it("veri gelince içeriğe verir", () => {
      render(<QueryView query={queryState({ data: ["Defne", "Can"] })}>{(names) => <p>{names.join(", ")}</p>}</QueryView>);
      expect(screen.getByText("Defne, Can")).toBeInTheDocument();
    });
  });
});
