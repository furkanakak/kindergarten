import { describe, expect, it } from "vitest";
import type { StaffModule } from "@/api/schema";
import { can, canOpenGuardians, type Viewer } from "./access";
import { isRouteVisible, visibleNavigation } from "./navigation";

const allFeatures = [
  "ATTENDANCE", "DAILY_REPORT", "MEDICATION", "HEALTH_CARD", "MEDIA", "ANNOUNCEMENTS", "EVENTS", "MENU", "HANDOVER", "POLLS",
  "MESSAGES", "FEES", "BULLETIN",
] as const;

// Sunucudaki StaffModules ile aynı paketler (shared/.../model/Modules.kt); /api/me hazır listeyi verir.
const base: StaffModule[] = ["ANNOUNCEMENTS", "DOCUMENTS", "MESSAGES"];
const allModules: StaffModule[] = [
  "ATTENDANCE", "DAILY_CARE", "HEALTH", "MEDIA", "POLLS", "APPROVALS", "PICKUP", "ANNOUNCEMENTS", "MENU", "BULLETIN",
  "DOCUMENTS", "MESSAGES", "FEES", "REPORTS", "PRE_REGISTRATION",
];
const accounting: StaffModule[] = [...base, "ATTENDANCE", "MENU", "BULLETIN", "FEES", "REPORTS", "PRE_REGISTRATION"];
const transport: StaffModule[] = [...base, "ATTENDANCE", "PICKUP"];

const teacher: Viewer = { role: "TEACHER", permissions: ["ENROLLMENT", "ORG_BROADCAST", "MENU", "REPORTS", "FEES"], features: allFeatures, modules: allModules };
const accountant: Viewer = { role: "STAFF", permissions: ["FEES", "ENROLLMENT"], features: allFeatures, modules: accounting };
const guardian: Viewer = { role: "GUARDIAN", permissions: [], features: allFeatures };
const driver: Viewer = { role: "DRIVER", permissions: ["TRANSPORT"], features: allFeatures, modules: transport };

describe("can", () => {
  it("rolü denetler", () => {
    expect(can(teacher, "PUT /api/groups/{groupId}/attendance")).toBe(true);
    // Yoklama servise açık (yalnızca rotasındaki çocuklar; kapsamı sunucu daraltır).
    expect(can(driver, "PUT /api/groups/{groupId}/attendance")).toBe(true);
    expect(can(guardian, "PUT /api/groups/{groupId}/attendance")).toBe(false);
    expect(can(teacher, "POST /api/staff")).toBe(false);
  });

  it("öğretmen aidatı da görür; servis görmez", () => {
    expect(can(accountant, "GET /api/fees/periods")).toBe(true);
    expect(can(teacher, "GET /api/fees/periods")).toBe(true);
    expect(can(driver, "GET /api/fees/periods")).toBe(false);
  });

  it("modül kişiye kapalıysa uç nokta gizlenir", () => {
    expect(can(accountant, "GET /api/participants/{participantId}/health-card")).toBe(false);
    expect(can(accountant, "GET /api/polls")).toBe(false);
    expect(can(accountant, "GET /api/bulletins")).toBe(true);
    expect(can(driver, "GET /api/bulletins")).toBe(false);
    expect(can(driver, "GET /api/participants/{participantId}/pickup-people")).toBe(true);
    // Müdür tek kişiye modül açar.
    expect(can({ ...accountant, modules: [...accounting, "HEALTH"] }, "GET /api/participants/{participantId}/health-card")).toBe(true);
    // Veliye modül denetimi uygulanmaz.
    expect(can(guardian, "GET /api/polls")).toBe(true);
  });

  it("öğretmen rotaları görür, kuramaz", () => {
    expect(can(teacher, "GET /api/transport/routes")).toBe(true);
    expect(can(teacher, "POST /api/transport/routes")).toBe(false);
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

  it("muhasebe ve öğretmen aidatı görür, servis görmez", () => {
    expect(hrefs(accountant)).toContain("/aidat");
    expect(hrefs(teacher)).toContain("/aidat");
    expect(hrefs(driver)).not.toContain("/aidat");
  });

  it("menüde olmayan bir alt sayfa, üst sayfasının kuralına uyar", () => {
    expect(isRouteVisible("/cocuklar/123", teacher)).toBe(true);
    expect(isRouteVisible("/cocuklar/123", guardian)).toBe(false);
    expect(isRouteVisible("/ayarlar", teacher)).toBe(false);
  });
});

describe("veli listesi", () => {
  it("personele (çocuğu açabilene) açık, veliye kapalı", () => {
    expect(canOpenGuardians(teacher)).toBe(true);
    expect(canOpenGuardians(accountant)).toBe(true);
    expect(canOpenGuardians(driver)).toBe(true);
    expect(canOpenGuardians(guardian)).toBe(false);
    expect(canOpenGuardians({ ...accountant, permissions: ["FEES"] })).toBe(false);
    expect(visibleNavigation(teacher).some((n) => n.href === "/veliler")).toBe(true);
    expect(visibleNavigation(guardian).some((n) => n.href === "/veliler")).toBe(false);
  });
});
