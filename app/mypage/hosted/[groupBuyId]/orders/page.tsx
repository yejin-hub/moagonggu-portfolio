import { HostOrderManagement } from "@/components/HostOrderManagement";
import { HostManagementNav } from "@/components/HostManagementNav";
import { MyPageShell } from "@/components/MyPageShell";
export default async function Page({params}:{params:Promise<{groupBuyId:string}>}) { const {groupBuyId}=await params;return <MyPageShell title="주문·1차금"><HostManagementNav groupId={groupBuyId}/><HostOrderManagement groupId={groupBuyId}/></MyPageShell>; }
