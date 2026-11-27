import { HostShipmentManagement } from "@/components/HostShipmentManagement";
import { MyPageShell } from "@/components/MyPageShell";
import { HostManagementNav } from "@/components/HostManagementNav";
export default async function Page({ params }: { params: Promise<{ groupBuyId: string }> }) { const { groupBuyId } = await params; return <MyPageShell title="국내 배송"><HostManagementNav groupId={groupBuyId}/><HostShipmentManagement groupId={groupBuyId}/></MyPageShell>; }
