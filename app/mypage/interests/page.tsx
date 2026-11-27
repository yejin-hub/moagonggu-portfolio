import { InterestDashboard } from "@/components/InterestDashboard";
import { MyPageShell } from "@/components/MyPageShell";

export default function Page() {
  return <MyPageShell title="관심 활동" description="찜한 공구, 팔로우한 공구장, 최근 본 공구를 한곳에서 확인하세요."><InterestDashboard /></MyPageShell>;
}
