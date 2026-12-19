import { Suspense } from "react";

import { PageSkeleton } from "@/components/tm/loading";

import { StaffMemberScreen } from "@/components/screens/staff";

async function Content({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <StaffMemberScreen id={decodeURIComponent(id)} />;
}

export default function Page({ params }: PageProps<"/staff/[id]">) {
  return (
    <Suspense fallback={<PageSkeleton />}>
      <Content params={params} />
    </Suspense>
  );
}
