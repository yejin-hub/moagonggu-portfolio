import { HostRecipientManagement } from "@/components/HostRecipientManagement";
import { MyPageShell } from "@/components/MyPageShell";
import { HostManagementNav } from "@/components/HostManagementNav";
export default async function Page({ params }: { params: Promise<{ groupBuyId:string }> }) { const {groupBuyId}=await params; return <MyPageShell title="배송지 수집"><HostManagementNav groupId={groupBuyId}/><HostRecipientManagement groupId={groupBuyId}/></MyPageShell>; }
