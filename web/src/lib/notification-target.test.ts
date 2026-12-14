import { describe, expect, it } from "vitest";
import { featureValues } from "@/api/schema";
import type { Viewer } from "./access";
import { notificationHref } from "./notification-target";

const guardian: Viewer = { role: "GUARDIAN", permissions: [], features: featureValues };
const teacher: Viewer = { role: "TEACHER", permissions: [], features: featureValues };

describe("bildirim hedefi", () => {
  it("mesaj bildirimi konuşmayı açar", () => {
    expect(notificationHref({ type: "message", data: { threadId: "t1" } }, guardian)).toBe("/mesajlar?k=t1");
  });
  it("aşı bildirimi veliye aşı kartını, öğretmene çocuğun sayfasını açar", () => {
    expect(notificationHref({ type: "vaccination_added", data: { participantId: "c1" } }, guardian)).toBe("/asilar");
    expect(notificationHref({ type: "vaccination_added", data: { participantId: "c1" } }, teacher)).toBe("/cocuklar/c1");
  });
  it("modül kapalıysa ya da tür bilinmiyorsa hedef yoktur", () => {
    const noMessages: Viewer = { ...guardian, features: featureValues.filter((f) => f !== "MESSAGES") };
    expect(notificationHref({ type: "message", data: { threadId: "t1" } }, noMessages)).toBeNull();
    expect(notificationHref({ type: "bilinmeyen" }, guardian)).toBeNull();
  });
});
