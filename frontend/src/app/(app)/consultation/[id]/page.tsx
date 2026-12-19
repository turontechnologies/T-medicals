import { Suspense } from "react";

import { PageSkeleton } from "@/components/tm/loading";

import { ConsultScreen } from "@/components/screens/consultation";

async function Content({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <ConsultScreen id={decodeURIComponent(id)} />;
}

export default function Page({ params }: PageProps<"/consultation/[id]">) {
  return (
    <Suspense fallback={<PageSkeleton />}>
      <Content params={params} />
    </Suspense>
  );
}
