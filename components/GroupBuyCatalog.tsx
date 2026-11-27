"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import Image from "next/image";
import { Image as ImageIcon } from "lucide-react";
import { readGroups, statusLabels, progressStatusLabels, type GroupPage } from "@/lib/group-buy-api";
import { CategorySelector, CategoryLabel } from "@/components/CategorySelector";
import { catalogQuery, parseCatalogFilters, type CatalogFilters } from "@/lib/catalog-filters";
import { FavoriteButton } from "@/components/FavoriteButton";
import { SearchDiscovery } from "@/components/SearchDiscovery";
import { RecruitmentDeadline } from "@/components/RecruitmentDeadline";
import { Select } from "@/components/ui/select";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { EmptyState } from "@/components/ui/empty-state";
import { Skeleton } from "@/components/ui/skeleton";

export function GroupBuyCatalog() {
  const [q, setQ] = useState(""); const [search, setSearch] = useState("");
  const [status, setStatus] = useState("RECRUITING"); const [page, setPage] = useState(0);
  const [sort, setSort] = useState<"latest"|"popular">("latest");
  const [result, setResult] = useState<GroupPage | null>(null); const [loading, setLoading] = useState(true);
  const [error, setError] = useState(""); const [retry, setRetry] = useState(0);
  const [categoryId, setCategoryId] = useState(""); const [ready, setReady] = useState(false);
  useEffect(() => {
    function restore() { const value = parseCatalogFilters(window.location.search); setQ(value.q); setSearch(value.q); setStatus(value.status); setPage(value.page); setCategoryId(value.categoryId); setSort(value.sort); setReady(true); }
    restore(); window.addEventListener("popstate", restore); return () => window.removeEventListener("popstate", restore);
  }, []);
  useEffect(() => {
    if (!ready) return;
    const controller = new AbortController(); setLoading(true); setError("");
    readGroups(`?${catalogQuery({ page, q: search, status, categoryId, sort })}`, controller.signal).then(response => response.json()).then((value: GroupPage) => {
      if (!controller.signal.aborted) { setResult(value); setLoading(false); }
    }).catch(reason => { if (!controller.signal.aborted) { setError(reason instanceof Error ? reason.message : "연결 실패"); setLoading(false); } });
    return () => controller.abort();
  }, [page, search, status, categoryId, sort, ready, retry]);
  function navigate(update: Partial<CatalogFilters>) {
    const value = { page, q: search, status, categoryId, sort, ...update };
    window.history.pushState(null, "", `${window.location.pathname}?${catalogQuery(value)}#group-buys`);
    setQ(value.q); setSearch(value.q); setStatus(value.status); setPage(value.page); setCategoryId(value.categoryId); setSort(value.sort);
  }
  return <section id="group-buys" className="scroll-mt-40 pt-12 sm:pt-16">
    <div className="flex items-end justify-between gap-4 border-b border-border pb-6"><div><p className="text-xs font-semibold tracking-widest text-brand-strong">DISCOVER TOGETHER</p><h2 className="mt-2 text-3xl font-bold tracking-tight">공구 둘러보기</h2><p className="mt-1 text-sm text-muted-foreground">참여 가능한 공구를 먼저 보여드려요.</p></div><span className="shrink-0 text-sm text-muted-foreground">{sort === "popular" ? "인기순" : "최신순"} · {loading ? "조회 중" : error ? "조회 실패" : `${result?.totalElements ?? 0}개`}</span></div>
    <div className="my-4 rounded-2xl border border-border bg-card p-3 shadow-sm sm:p-4"><CategorySelector filter value={categoryId} onChange={value => navigate({ categoryId: value, page: 0 })}/><form onSubmit={event => { event.preventDefault(); navigate({ q: q.trim(), page: 0 }); }} className="mt-3 grid items-start gap-2 sm:grid-cols-[minmax(0,1fr)_150px] lg:grid-cols-[minmax(0,1fr)_150px_120px_auto]"><SearchDiscovery value={q} submittedValue={search} status={status} categoryId={categoryId} resultCount={!loading && !error ? result?.totalElements : undefined} onChange={setQ} onSearch={value => navigate({ q: value.trim(), page: 0 })}/><Select aria-label="공구 상태" value={status} onChange={event => navigate({ status: event.target.value, page: 0 })}><option value="RECRUITING">모집 중</option><option value="CLOSED">모집 마감</option><option value="COMPLETED">공구 완료</option><option value="ALL">모든 상태</option></Select><Select aria-label="공구 정렬" value={sort} onChange={event => navigate({ sort: event.target.value as "latest"|"popular", page: 0 })}><option value="latest">최신순</option><option value="popular">인기순</option></Select><Button>검색</Button></form><button type="button" onClick={() => navigate({ q: "", status: "RECRUITING", categoryId: "", page: 0, sort: "latest" })} className="mt-2 rounded text-xs font-medium text-muted-foreground underline underline-offset-4 hover:text-foreground">필터 초기화 · 전체 카테고리 보기</button></div>
    {loading ? <div role="status" className="grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-4" aria-label="공구 목록을 불러오는 중입니다.">{[0, 1, 2, 3].map(item => <div key={item} className="overflow-hidden rounded-xl border bg-card p-3"><Skeleton className="aspect-square w-full"/><Skeleton className="mt-3 h-4 w-3/4"/><Skeleton className="mt-2 h-3 w-full"/></div>)}</div>
      : error ? <div role="alert"><p>{error}</p><Button type="button" variant="outline" onClick={() => setRetry(value => value + 1)} className="mt-3">다시 시도</Button></div>
      : !result?.content.length ? <EmptyState title="표시할 공구가 없습니다" description="다른 검색어나 필터를 선택해 보세요. 등록된 공구만 표시합니다." />
      : <div className="grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-4">{result.content.map(group => <div key={group.id} className="group relative min-w-0 overflow-hidden rounded-xl border border-border bg-card shadow-sm transition hover:-translate-y-0.5 hover:border-border hover:shadow-md"><div className="absolute right-2 top-2 z-10"><FavoriteButton groupId={group.id} compact /></div><Link href={`/group-buys/${group.id}`} className="block focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"><div className="relative flex aspect-square items-center justify-center overflow-hidden bg-muted text-muted-foreground">{group.coverImageUrl ? <Image src={group.coverImageUrl} alt={group.title} fill unoptimized sizes="(max-width: 767px) 50vw, (max-width: 1279px) 33vw, 25vw" className="object-cover transition duration-300 group-hover:scale-[1.03]"/> : <ImageIcon size={32} strokeWidth={1}/>}</div><div className="p-3"><div className="truncate"><CategoryLabel id={group.categoryId}/></div><div className="mt-2"><Badge variant={group.progressStatus === "SOLD_OUT" ? "outline" : "default"} className={group.progressStatus === "SOLD_OUT" ? "border-red-700 bg-red-700 text-white" : undefined}>{group.progressStatus === "SOLD_OUT" ? "품절 · " : ""}{group.progressStatus ? progressStatusLabels[group.progressStatus] : statusLabels[group.status]}</Badge></div><h3 className="mt-2 line-clamp-2 break-words text-sm font-bold leading-5 sm:text-[15px]">{group.title}</h3>{group.status === "RECRUITING" && (!group.progressStatus || group.progressStatus === "RECRUITING" || group.progressStatus === "SOLD_OUT") && typeof group.availableQuantity === "number" && <p className="mt-2 text-xs font-medium text-muted-foreground">남은 모집 가능 수량 {group.availableQuantity}개</p>}<RecruitmentDeadline group={group} className="mt-2 block"/></div></Link></div>)}</div>}
    {!loading && !error && result && result.totalPages > 0 && <nav aria-label="공구 페이지" className="mt-8 flex items-center justify-center gap-4"><Button type="button" variant="outline" disabled={page === 0} onClick={() => navigate({ page: page - 1 })}>이전</Button><span aria-live="polite" className="text-sm font-medium">{page + 1} / {result.totalPages}</span><Button type="button" variant="outline" disabled={page + 1 >= result.totalPages} onClick={() => navigate({ page: page + 1 })}>다음</Button></nav>}
  </section>;
}
