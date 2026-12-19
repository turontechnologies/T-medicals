import { Suspense } from "react";

import { ConsultScreen } from "@/components/screens/consultation";

async function Content({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <ConsultScreen id={decodeURIComponent(id)} />;
}

export default function Page({ params }: PageProps<"/consultation/[id]">) {
  return (
    <Suspense fallback={null}>
      <Content params={params} />
    </Suspense>
  );
}
