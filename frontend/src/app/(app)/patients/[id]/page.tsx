import { Suspense } from "react";

import { PageSkeleton } from "@/components/tm/loading";

import { PatientScreen } from "@/components/screens/patients";

// Cache Components: route params are request data, so read them inside Suspense.
async function Content({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <PatientScreen id={decodeURIComponent(id)} />;
}

export default function Page({ params }: PageProps<"/patients/[id]">) {
  return (
    <Suspense fallback={<PageSkeleton />}>
      <Content params={params} />
    </Suspense>
  );
}
