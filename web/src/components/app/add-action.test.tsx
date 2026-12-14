import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { AddActionProvider, useAddActionClaimed, useOwnAddAction } from "./add-action";

function Fab() {
  return useAddActionClaimed() ? null : <button type="button">Hızlı işlemler</button>;
}

function Screen({ ownsAdd }: { ownsAdd: boolean }) {
  useOwnAddAction(ownsAdd);
  return <p>ekran</p>;
}

describe("bir ekranda iki + olmaz", () => {
  it("kendi ekleme düğmesi olan ekran açıkken hızlı işlem düğmesi gizlenir", () => {
    const { rerender } = render(
      <AddActionProvider>
        <Screen ownsAdd={false} />
        <Fab />
      </AddActionProvider>,
    );
    expect(screen.getByRole("button", { name: "Hızlı işlemler" })).toBeInTheDocument();

    rerender(
      <AddActionProvider>
        <Screen ownsAdd />
        <Fab />
      </AddActionProvider>,
    );
    expect(screen.queryByRole("button", { name: "Hızlı işlemler" })).not.toBeInTheDocument();
  });

  it("ekran kapanınca hızlı işlem düğmesi geri gelir", () => {
    const { rerender } = render(
      <AddActionProvider>
        <Screen ownsAdd />
        <Fab />
      </AddActionProvider>,
    );
    expect(screen.queryByRole("button", { name: "Hızlı işlemler" })).not.toBeInTheDocument();
    rerender(
      <AddActionProvider>
        <Fab />
      </AddActionProvider>,
    );
    expect(screen.getByRole("button", { name: "Hızlı işlemler" })).toBeInTheDocument();
  });
});
