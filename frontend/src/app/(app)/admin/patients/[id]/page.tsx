import { Suspense } from "react";

import { AdminPatientScreen } from "@/components/screens/admin";
import { PageSkeleton } from "@/components/tm/loading";

async function Content({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <AdminPatientScreen id={decodeURIComponent(id)} />;
}

export default function Page({ params }: PageProps<"/admin/patients/[id]">) {
  return (
    <Suspense fallback={<PageSkeleton />}>
      <Content params={params} />
    </Suspense>
  );
}
