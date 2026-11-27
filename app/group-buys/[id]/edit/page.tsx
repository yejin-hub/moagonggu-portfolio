import { GroupBuyEditForm } from "@/components/GroupBuyEditForm";

export const instant = false;

export default async function EditGroupBuyPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <GroupBuyEditForm id={id} />;
}
