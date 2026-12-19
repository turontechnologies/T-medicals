import { Suspense } from "react";

import { PageSkeleton } from "@/components/tm/loading";

import { BillScreen } from "@/components/screens/finance";

async function Content({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <BillScreen id={decodeURIComponent(id)} />;
}

export default function Page({ params }: PageProps<"/finance/bills/[id]">) {
  return (
    <Suspense fallback={<PageSkeleton />}>
      <Content params={params} />
    </Suspense>
  );
}
