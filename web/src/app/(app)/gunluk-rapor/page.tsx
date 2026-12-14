import type { Metadata } from "next";
import { DailyReportScreen } from "@/features/daily-report/daily-report-screen";

export const metadata: Metadata = { title: "Günlük rapor" };

/** Oturum alanı tarayıcıda çizilir; anında gezinme doğrulaması uygulanmaz (bkz. (app)/layout.tsx). */
export const instant = false;

export default function DailyReportPage() {
  return <DailyReportScreen />;
}
