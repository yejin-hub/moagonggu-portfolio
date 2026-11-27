import { AnnouncementPanel } from "@/components/AnnouncementPanel";
import { HostManagementNav } from "@/components/HostManagementNav";
import { MyPageShell } from "@/components/MyPageShell";

export default async function Page({ params }: { params: Promise<{ groupBuyId: string }> }) {
  const { groupBuyId } = await params;
  return <MyPageShell title="공지사항 관리"><HostManagementNav groupId={groupBuyId}/><AnnouncementPanel groupId={groupBuyId} management /></MyPageShell>;
}
