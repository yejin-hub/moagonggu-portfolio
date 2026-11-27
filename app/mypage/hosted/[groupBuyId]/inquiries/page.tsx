import { HostInquiryManagement } from "@/components/HostInquiryManagement";
import { HostManagementNav } from "@/components/HostManagementNav";
import { MyPageShell } from "@/components/MyPageShell";

export default async function Page({ params }: { params: Promise<{ groupBuyId: string }> }) {
  const { groupBuyId } = await params;
  return <MyPageShell title="1:1 문의 관리"><HostManagementNav groupId={groupBuyId}/><HostInquiryManagement groupId={groupBuyId}/></MyPageShell>;
}
