import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import type { GroupDto } from "@/api/schema";
import { filterGroups, GroupSelect } from "./pickers";

vi.mock("./session-context", () => ({ useSession: () => ({ today: "2026-12-14" }) }));

const names = ["Gelincikler", "Laleler", "Papatyalar", "Menekşeler", "Güller", "Zambaklar", "İnciler"];
const groups = names.map((name, i) => ({ id: `g${i}`, name }) as GroupDto);

describe("GroupSelect", () => {
  it("aramada Türkçe büyük / küçük harfe bakmaz", () => {
    expect(filterGroups(groups, "lale").map((g) => g.name)).toEqual(["Laleler"]);
    expect(filterGroups(groups, "İNCİLER").map((g) => g.name)).toEqual(["İnciler"]);
    expect(filterGroups(groups, "  ")).toHaveLength(7);
  });

  it("çok sınıfta sonda aramalı seçici açılır ve seçim yapılır", async () => {
    const onChange = vi.fn();
    render(<GroupSelect groups={groups} value="g0" onChange={onChange} />);
    expect(screen.getAllByRole("button", { pressed: false }).length).toBeGreaterThan(5);

    await userEvent.click(screen.getByRole("button", { name: /Tüm sınıflar/ }));
    const dialog = screen.getByRole("dialog");
    await userEvent.type(within(dialog).getByLabelText("Sınıf ara"), "papa");
    await userEvent.click(within(dialog).getByRole("button", { name: /Papatyalar/ }));
    expect(onChange).toHaveBeenCalledWith("g2");
  });

  it("az sınıfta arama çipi yok", () => {
    render(<GroupSelect groups={groups.slice(0, 3)} value="g0" onChange={() => {}} />);
    expect(screen.queryByRole("button", { name: /Tüm sınıflar/ })).toBeNull();
  });
});
