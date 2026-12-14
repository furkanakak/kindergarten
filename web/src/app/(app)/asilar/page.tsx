import type { Metadata } from "next";
import { VaccinationScreen } from "@/features/vaccination/vaccinations";

export const metadata: Metadata = { title: "Aşı kartı" };

export default function VaccinationsPage() {
  return <VaccinationScreen />;
}
