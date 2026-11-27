import { HostManagementSummary } from "@/components/HostManagementSummary";
import { MyPageShell } from "@/components/MyPageShell";
import { HostManagementNav } from "@/components/HostManagementNav";
export default async function Page({params}:{params:Promise<{groupBuyId:string}>}) {const {groupBuyId}=await params;return <MyPageShell title="공구 진행 요약"><HostManagementNav groupId={groupBuyId}/><HostManagementSummary groupId={groupBuyId}/></MyPageShell>;}
