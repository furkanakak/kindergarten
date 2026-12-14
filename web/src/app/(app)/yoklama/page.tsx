import type { Metadata } from "next";
import { AttendanceScreen } from "@/features/attendance/attendance-sheet";

export const metadata: Metadata = { title: "Yoklama" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function AttendancePage() {
  return <AttendanceScreen />;
}
