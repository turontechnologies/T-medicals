import { Suspense } from "react";

import { PageSkeleton } from "@/components/tm/loading";

import { PharmacyTaskScreen } from "@/components/screens/pharmacy";

async function Content({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <PharmacyTaskScreen id={decodeURIComponent(id)} />;
}

export default function Page({ params }: PageProps<"/pharmacy/tasks/[id]">) {
  return (
    <Suspense fallback={<PageSkeleton />}>
      <Content params={params} />
    </Suspense>
  );
}
