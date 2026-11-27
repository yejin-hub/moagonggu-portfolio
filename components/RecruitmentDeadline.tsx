"use client";

import { useEffect, useState } from "react";
import type { GroupSummary } from "@/lib/group-buy-api";

type DeadlineState = { label: string; imminent: boolean; state: "OPEN" | "TIME_CLOSED" | "SOLD_OUT" | "SCHEDULED" | "CANCELLED" };

export function recruitmentDeadlineState(group: Pick<GroupSummary, "status" | "progressStatus" | "availableQuantity" | "recruitmentEndsAt">, now: number): DeadlineState {
  const end = Date.parse(group.recruitmentEndsAt);
  if (group.status === "CANCELLED" || group.progressStatus === "CANCELLED") return { label: "공구 취소", imminent: false, state: "CANCELLED" };
  if (group.progressStatus === "RECRUITMENT_SUCCESS" || group.progressStatus === "IN_PROGRESS" || group.progressStatus === "COMPLETED")
    return { label: "모집 성사", imminent: false, state: "TIME_CLOSED" };
  if (group.progressStatus === "FAILED") return { label: "모집 무산", imminent: false, state: "TIME_CLOSED" };
  if (group.progressStatus === "RECRUITMENT_CLOSED") return { label: "입금 확인 유예", imminent: false, state: "TIME_CLOSED" };
  if (group.status === "FULL")
    return { label: "입금 확인 대기", imminent: false, state: "SOLD_OUT" };
  if (!Number.isFinite(end) || end <= now || group.status === "CLOSED")
    return { label: "모집 마감", imminent: false, state: "TIME_CLOSED" };
  if (group.progressStatus === "SOLD_OUT"
      || (group.progressStatus === "RECRUITING" && group.availableQuantity === 0))
    return { label: "입금 확인 대기", imminent: false, state: "SOLD_OUT" };
  if (group.progressStatus === "SCHEDULED") return { label: "모집 예정", imminent: false, state: "SCHEDULED" };
  const remaining = end - now; const imminent = remaining <= 24 * 60 * 60 * 1000;
  const days = Math.floor(remaining / 86400000); const hours = Math.floor((remaining % 86400000) / 3600000);
  const minutes = Math.floor((remaining % 3600000) / 60000); const seconds = Math.floor((remaining % 60000) / 1000);
  const time = days > 0 ? `${days}일 ${hours}시간` : hours > 0 ? `${hours}시간 ${minutes}분` : minutes > 0 ? `${minutes}분 ${seconds}초` : `${seconds}초`;
  return { label: `${imminent ? "마감 임박" : "마감까지"} · ${time}`, imminent, state: "OPEN" };
}

export function RecruitmentDeadline({ group, className = "" }: { group: Pick<GroupSummary, "status" | "progressStatus" | "availableQuantity" | "recruitmentEndsAt">; className?: string }) {
  const [now, setNow] = useState<number | null>(null);
  useEffect(() => {
    const update = () => setNow(Date.now()); update();
    const timer = window.setInterval(update, 1000); return () => window.clearInterval(timer);
  }, []);
  if (typeof now !== "number") return <span className={`text-[11px] text-muted-foreground ${className}`}>마감 시간 확인 중</span>;
  const deadline = recruitmentDeadlineState(group, now);
  return <span aria-live="polite" className={`${deadline.imminent ? "font-semibold text-brand-strong" : "text-muted-foreground"} text-[11px] ${className}`}>{deadline.label}</span>;
}
