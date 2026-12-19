import { Suspense } from "react";

import { PharmacyTaskScreen } from "@/components/screens/pharmacy";

async function Content({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <PharmacyTaskScreen id={decodeURIComponent(id)} />;
}

export default function Page({ params }: PageProps<"/pharmacy/tasks/[id]">) {
  return (
    <Suspense fallback={null}>
      <Content params={params} />
    </Suspense>
  );
}
