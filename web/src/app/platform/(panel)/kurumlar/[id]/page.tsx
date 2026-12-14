import type { Metadata } from "next";
import { Suspense } from "react";
import { OrganizationDetailScreen } from "@/features/platform/organization-detail";
import { Loading } from "@/components/ui/feedback";

export const metadata: Metadata = { title: "Kurum · Platform Yönetimi" };

export default function OrganizationPage() {
  return (
    <Suspense fallback={<Loading />}>
      <OrganizationDetailScreen />
    </Suspense>
  );
}
