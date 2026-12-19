import { Suspense } from "react";

import { HospitalScreen } from "@/components/screens/admin";
import { PageSkeleton } from "@/components/tm/loading";

async function Content({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <HospitalScreen id={decodeURIComponent(id)} />;
}

export default function Page({ params }: PageProps<"/admin/hospitals/[id]">) {
  return (
    <Suspense fallback={<PageSkeleton />}>
      <Content params={params} />
    </Suspense>
  );
}
