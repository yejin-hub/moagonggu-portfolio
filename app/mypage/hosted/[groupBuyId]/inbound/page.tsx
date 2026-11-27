import { HostInboundAndPayments } from "@/components/HostInboundAndPayments";
import { MyPageShell } from "@/components/MyPageShell";
import { HostManagementNav } from "@/components/HostManagementNav";
export default async function Page({ params }: { params: Promise<{ groupBuyId: string }> }) { const { groupBuyId } = await params; return <MyPageShell title="해외 주문·입고"><HostManagementNav groupId={groupBuyId}/><HostInboundAndPayments groupId={groupBuyId} mode="inbound"/></MyPageShell>; }
