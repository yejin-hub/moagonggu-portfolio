"use client";

import { useEffect, useState } from "react";
import Image from "next/image";
import Link from "next/link";
import { Image as ImageIcon, Trash2 } from "lucide-react";
import { backendMutation, backendUrl } from "@/lib/backend-auth";
import { formatDate, progressStatusLabels, statusLabels, type FollowedHost, type SavedGroup, type ViewedGroup } from "@/lib/group-buy-api";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { EmptyState } from "@/components/ui/empty-state";

export function InterestDashboard() {
  const [favorites, setFavorites] = useState<SavedGroup[]>([]);
  const [follows, setFollows] = useState<FollowedHost[]>([]);
  const [recent, setRecent] = useState<ViewedGroup[]>([]);
  const [loading, setLoading] = useState(true); const [error, setError] = useState("");

  async function load() {
    setLoading(true); setError("");
    try {
      const responses = await Promise.all(["favorites", "follows", "recent-group-views"].map(path =>
        fetch(`${backendUrl}/api/me/${path}`, { credentials: "include", cache: "no-store" })));
      if (responses.some(response => !response.ok)) throw new Error();
      const [favoriteData, followData, recentData] = await Promise.all(responses.map(response => response.json()));
      setFavorites(favoriteData); setFollows(followData); setRecent(recentData);
    } catch { setError("관심 활동을 불러오지 못했습니다."); }
    finally { setLoading(false); }
  }
  useEffect(() => { void load(); }, []);

  async function removeRecent(groupId?: string) {
    const path = groupId ? `/api/me/recent-group-views/${encodeURIComponent(groupId)}` : "/api/me/recent-group-views";
    const response = await backendMutation(path, { method: "DELETE" });
    if (!response.ok) { window.alert("최근 본 기록을 삭제하지 못했습니다."); return; }
    setRecent(current => groupId ? current.filter(item => item.groupBuy.id !== groupId) : []);
  }

  if (loading) return <p role="status" className="py-16 text-center text-sm text-muted-foreground">관심 활동을 불러오는 중입니다.</p>;
  if (error) return <div role="alert" className="rounded-2xl border p-6"><p>{error}</p><Button variant="outline" className="mt-3" onClick={load}>다시 시도</Button></div>;
  return <div className="space-y-10">
    <Section title="찜한 공구" count={favorites.length} empty="아직 찜한 공구가 없습니다.">
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">{favorites.map(item => <GroupCard key={item.groupBuy.id} group={item.groupBuy} meta={`찜 ${formatDate(item.savedAt)}`} />)}</div>
    </Section>
    <Section title="팔로우한 공구장" count={follows.length} empty="아직 팔로우한 공구장이 없습니다.">
      <ul className="grid gap-3 sm:grid-cols-2">{follows.map(host => <li key={host.id} className="rounded-2xl border border-border bg-card p-5 shadow-sm">
        <div className="flex items-center justify-between gap-3"><div><p className="font-bold">{host.nickname}</p><p className="mt-1 text-xs text-muted-foreground">팔로우 {formatDate(host.followedAt)}</p></div><Button asChild variant="outline" size="sm"><Link href={`/profiles/${host.id}`}>프로필</Link></Button></div>
        <div className="mt-4 flex flex-wrap gap-2">{host.groupBuys.filter(group => group.progressStatus === "RECRUITING" || group.progressStatus === "SCHEDULED").slice(0, 3).map(group => <Link key={group.id} href={`/group-buys/${group.id}`} className="rounded-lg bg-secondary px-3 py-2 text-xs font-semibold text-brand-strong hover:bg-accent">{group.title}</Link>)}</div>
      </li>)}</ul>
    </Section>
    <section><div className="mb-4 flex items-center justify-between border-b pb-3"><div><h2 className="text-xl font-bold">최근 본 공구</h2><p className="mt-1 text-xs text-muted-foreground">최신순 최대 20개</p></div>{recent.length > 0 && <Button variant="outline" size="sm" onClick={() => removeRecent()}>전체 삭제</Button>}</div>
      {recent.length === 0 ? <EmptyState title="최근 본 공구가 없습니다" description="공구 상세를 방문하면 여기에 최신순으로 표시됩니다." /> : <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">{recent.map(item => <div key={item.groupBuy.id} className="relative"><GroupCard group={item.groupBuy} meta={`조회 ${formatDate(item.viewedAt)}`} /><button type="button" aria-label={`${item.groupBuy.title} 최근 기록 삭제`} onClick={() => removeRecent(item.groupBuy.id)} className="absolute right-2 top-2 rounded-full bg-card/95 p-2 text-muted-foreground shadow hover:text-destructive"><Trash2 size={16}/></button></div>)}</div>}
    </section>
  </div>;
}

function Section({ title, count, empty, children }: { title: string; count: number; empty: string; children: React.ReactNode }) {
  return <section><div className="mb-4 flex items-end justify-between border-b pb-3"><h2 className="text-xl font-bold">{title}</h2><span className="text-xs text-muted-foreground">{count}개</span></div>{count === 0 ? <EmptyState title={empty} /> : children}</section>;
}

function GroupCard({ group, meta }: { group: SavedGroup["groupBuy"]; meta: string }) {
  const label = group.progressStatus ? progressStatusLabels[group.progressStatus] : statusLabels[group.status];
  return <Link href={`/group-buys/${group.id}`} className="group overflow-hidden rounded-2xl border border-border bg-card shadow-sm hover:border-primary/60">
    <div className="relative flex aspect-[16/9] items-center justify-center overflow-hidden bg-muted text-muted-foreground">{group.coverImageUrl ? <Image src={group.coverImageUrl} alt={group.title} fill unoptimized className="object-cover transition group-hover:scale-[1.02]"/> : <ImageIcon/>}</div>
    <div className="p-4"><Badge variant={group.progressStatus === "SOLD_OUT" ? "outline" : "secondary"} className={group.progressStatus === "SOLD_OUT" ? "border-red-700 bg-red-700 text-white" : undefined}>{group.progressStatus === "SOLD_OUT" ? "품절 · " : ""}{label}</Badge><h3 className="mt-2 line-clamp-2 font-bold">{group.title}</h3><p className="mt-2 text-xs text-muted-foreground">{meta}</p></div>
  </Link>;
}
