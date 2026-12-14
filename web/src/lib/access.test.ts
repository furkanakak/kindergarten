import { describe, expect, it } from "vitest";
import { can, type Viewer } from "./access";
import { isRouteVisible, visibleNavigation } from "./navigation";

const allFeatures = ["ATTENDANCE", "DAILY_REPORT", "MEDICATION", "MEDIA", "ANNOUNCEMENTS", "EVENTS", "MENU", "HANDOVER", "POLLS", "MESSAGES", "FEES"] as const;

const teacher: Viewer = { role: "TEACHER", permissions: [], features: allFeatures };
const accountant: Viewer = { role: "STAFF", permissions: ["FEES"], features: allFeatures };
const guardian: Viewer = { role: "GUARDIAN", permissions: [], features: allFeatures };
const driver: Viewer = { role: "DRIVER", permissions: [], features: allFeatures };

describe("can", () => {
  it("rolü denetler", () => {
    expect(can(teacher, "PUT /api/groups/{groupId}/attendance")).toBe(true);
    expect(can(driver, "PUT /api/groups/{groupId}/attendance")).toBe(false);
    expect(can(driver, "GET /api/groups/{groupId}/attendance")).toBe(true);
  });

  it("aidat ekranı FEES izni ister", () => {
    expect(can(accountant, "GET /api/fees/periods")).toBe(true);
    expect(can(teacher, "GET /api/fees/periods")).toBe(false);
  });

  it("roller birleşir: servis paketli öğretmen servis uçlarını da çağırır", () => {
    const teacherDriver: Viewer = { role: "TEACHER", roles: ["TEACHER", "DRIVER"], permissions: ["TRANSPORT"], features: allFeatures };
    expect(can(teacherDriver, "GET /api/transport/routes")).toBe(true);
    expect(can(teacherDriver, "PUT /api/groups/{groupId}/attendance")).toBe(true);
    expect(can(teacher, "GET /api/transport/routes")).toBe(false);
    expect(can(teacherDriver, "POST /api/transport/routes")).toBe(false);
  });

  it("kurumda kapalı modül hiç kimseye görünmez", () => {
    const withoutFees: Viewer = { ...accountant, features: allFeatures.filter((f) => f !== "FEES") };
    expect(can(withoutFees, "GET /api/fees/periods")).toBe(false);
  });
});

describe("menü", () => {
  const hrefs = (v: Viewer) => visibleNavigation(v).map((i) => i.href);

  it("veli aidatını görür ama personel ekranlarını görmez", () => {
    expect(hrefs(guardian)).toContain("/aidat");
    expect(hrefs(guardian)).not.toContain("/yoklama");
    expect(hrefs(guardian)).not.toContain("/cocuklar");
  });

  it("muhasebe aidatı görür, öğretmen görmez", () => {
    expect(hrefs(accountant)).toContain("/aidat");
    expect(hrefs(teacher)).not.toContain("/aidat");
  });

  it("menüde olmayan bir alt sayfa, üst sayfasının kuralına uyar", () => {
    expect(isRouteVisible("/cocuklar/123", teacher)).toBe(true);
    expect(isRouteVisible("/cocuklar/123", guardian)).toBe(false);
    expect(isRouteVisible("/ayarlar", teacher)).toBe(false);
  });
});
