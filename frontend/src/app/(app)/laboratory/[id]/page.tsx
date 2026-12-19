import { Suspense } from "react";

import { PageSkeleton } from "@/components/tm/loading";

import { LabTaskScreen } from "@/components/screens/laboratory";

async function Content({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <LabTaskScreen id={decodeURIComponent(id)} />;
}

export default function Page({ params }: PageProps<"/laboratory/[id]">) {
  return (
    <Suspense fallback={<PageSkeleton />}>
      <Content params={params} />
    </Suspense>
  );
}
