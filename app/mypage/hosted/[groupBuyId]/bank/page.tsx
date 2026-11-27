import { BankTransferManagement } from "@/components/BankTransferManagement";
import { MyPageShell } from "@/components/MyPageShell";
export default async function Page({params}:{params:Promise<{groupBuyId:string}>}) {const {groupBuyId}=await params;return <MyPageShell title="입금 계좌 설정" description="변경 사항은 이후 주문에만 반영됩니다."><BankTransferManagement groupId={groupBuyId}/></MyPageShell>;}
