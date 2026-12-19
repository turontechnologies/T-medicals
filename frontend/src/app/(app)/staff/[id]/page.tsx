import { Suspense } from "react";

import { StaffMemberScreen } from "@/components/screens/staff";

async function Content({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <StaffMemberScreen id={decodeURIComponent(id)} />;
}

export default function Page({ params }: PageProps<"/staff/[id]">) {
  return (
    <Suspense fallback={null}>
      <Content params={params} />
    </Suspense>
  );
}
