import { MyPageData } from "@/components/MyPageData";
import { MyPageShell } from "@/components/MyPageShell";
export default function Page(){return <MyPageShell title="내 주문" description="참여 공구별로 입금 상태와 취소 이력을 확인하세요."><MyPageData view="orders"/></MyPageShell>;}
