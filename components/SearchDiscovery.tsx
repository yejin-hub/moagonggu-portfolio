"use client";

import { useEffect, useId, useState } from "react";
import { useRouter } from "next/navigation";
import { Search, TrendingUp } from "lucide-react";
import { backendUrl } from "@/lib/backend-auth";
import { Input } from "@/components/ui/input";

type Suggestion = { id: string; title: string };
type PopularSearch = { keyword: string; searchCount: number };

export function SearchDiscovery({ value, submittedValue, status, categoryId, resultCount, onChange, onSearch }: {
  value: string; submittedValue: string; status: string; categoryId: string; resultCount?: number;
  onChange: (value: string) => void; onSearch: (value: string) => void;
}) {
  const router = useRouter(); const listId = useId();
  const [suggestions, setSuggestions] = useState<Suggestion[]>([]);
  const [similar, setSimilar] = useState<Suggestion[]>([]);
  const [popular, setPopular] = useState<PopularSearch[]>([]);
  const [open, setOpen] = useState(false); const [activeIndex, setActiveIndex] = useState(-1);
  const [suggestionLoading, setSuggestionLoading] = useState(false); const [suggestionError, setSuggestionError] = useState(false);

  useEffect(() => {
    fetch(`${backendUrl}/api/group-buys/search/popular`, { cache: "no-store" })
      .then(response => response.ok ? response.json() : Promise.reject())
      .then((value: PopularSearch[]) => setPopular(value)).catch(() => setPopular([]));
  }, []);

  useEffect(() => {
    const keyword = value.trim(); setActiveIndex(-1); setSuggestionError(false);
    if (!keyword) { setSuggestions([]); setOpen(false); setSuggestionLoading(false); return; }
    const controller = new AbortController(); setSuggestionLoading(true);
    const timer = window.setTimeout(() => {
      fetch(`${backendUrl}/api/group-buys/search/suggestions?${searchParams(keyword, status, categoryId)}`, {
        cache: "no-store", signal: controller.signal,
      }).then(response => response.ok ? response.json() : Promise.reject())
        .then((items: Suggestion[]) => { setSuggestions(items); setOpen(true); setSuggestionLoading(false); })
        .catch(() => { if (!controller.signal.aborted) { setSuggestionError(true); setSuggestionLoading(false); } });
    }, 250);
    return () => { window.clearTimeout(timer); controller.abort(); };
  }, [value, status, categoryId]);

  useEffect(() => {
    const keyword = submittedValue.trim();
    if (resultCount === undefined || resultCount >= 3 || keyword.length < 2) { setSimilar([]); return; }
    const controller = new AbortController();
    fetch(`${backendUrl}/api/group-buys/search/similar?${searchParams(keyword, status, categoryId)}`, {
      cache: "no-store", signal: controller.signal,
    }).then(response => response.ok ? response.json() : Promise.reject())
      .then((items: Suggestion[]) => { if (!controller.signal.aborted) setSimilar(items); })
      .catch(() => { if (!controller.signal.aborted) setSimilar([]); });
    return () => controller.abort();
  }, [resultCount, submittedValue, status, categoryId]);

  function choose(item: Suggestion) { setOpen(false); router.push(`/group-buys/${encodeURIComponent(item.id)}`); }
  function handleKeyDown(event: React.KeyboardEvent<HTMLInputElement>) {
    if (event.key === "Escape") { setOpen(false); setActiveIndex(-1); return; }
    if (!open || suggestions.length === 0) return;
    if (event.key === "ArrowDown") { event.preventDefault(); setActiveIndex(index => (index + 1) % suggestions.length); }
    else if (event.key === "ArrowUp") { event.preventDefault(); setActiveIndex(index => index <= 0 ? suggestions.length - 1 : index - 1); }
    else if (event.key === "Enter" && activeIndex >= 0) { event.preventDefault(); choose(suggestions[activeIndex]); }
  }

  return <div className="relative min-w-0">
    <div className="relative"><Search aria-hidden="true" className="pointer-events-none absolute left-3 top-1/2 z-10 -translate-y-1/2 text-muted-foreground" size={17}/><Input type="search" role="combobox" aria-label="공구 제목 검색" aria-autocomplete="list" aria-controls={listId} aria-expanded={open} aria-activedescendant={activeIndex >= 0 ? `${listId}-${activeIndex}` : undefined} maxLength={200} value={value} onChange={event => onChange(event.target.value)} onFocus={() => value.trim() && setOpen(true)} onKeyDown={handleKeyDown} className="pl-10" placeholder="공구 제목으로 검색"/></div>
    {open && <div className="absolute inset-x-0 top-full z-30 mt-1 overflow-hidden rounded-xl border border-primary/30 bg-card shadow-lg"><ul id={listId} role="listbox" className="max-h-64 overflow-y-auto py-1">{suggestions.map((item, index) => <li key={item.id} id={`${listId}-${index}`} role="option" aria-selected={index === activeIndex}><button type="button" onMouseDown={event => event.preventDefault()} onClick={() => choose(item)} className={`min-h-11 w-full px-4 py-2 text-left text-sm ${index === activeIndex ? "bg-secondary text-brand-strong" : "hover:bg-accent"}`}>{item.title}</button></li>)}</ul>{suggestionLoading && <p role="status" className="px-4 py-3 text-xs text-muted-foreground">검색어를 확인하는 중입니다.</p>}{!suggestionLoading && !suggestionError && suggestions.length === 0 && <p className="px-4 py-3 text-xs text-muted-foreground">일치하는 공구 제목이 없습니다.</p>}{suggestionError && <p role="status" className="px-4 py-3 text-xs text-destructive">자동완성을 불러오지 못했습니다.</p>}</div>}
    {popular.length > 0 && !value.trim() && <div className="mt-3 flex flex-wrap items-center gap-2" aria-label="최근 7일 인기 검색어"><span className="inline-flex items-center gap-1 text-xs font-semibold text-brand-strong"><TrendingUp size={14}/>인기 검색어</span>{popular.map((item, index) => <button key={item.keyword} type="button" onClick={() => { onChange(item.keyword); onSearch(item.keyword); }} className="rounded-full border border-primary/30 bg-secondary/60 px-3 py-1.5 text-xs hover:bg-accent"><span className="mr-1 font-bold text-brand-strong">{index + 1}</span>{item.keyword}</button>)}</div>}
    {similar.length > 0 && <div className="mt-3 rounded-xl border border-primary/20 bg-secondary/40 p-3"><p className="text-xs font-semibold text-brand-strong">혹시 이 공구를 찾으셨나요?</p><div className="mt-2 flex flex-wrap gap-2">{similar.map(item => <button key={item.id} type="button" onClick={() => choose(item)} className="rounded-lg bg-card px-3 py-2 text-xs font-medium shadow-sm hover:text-brand-strong">{item.title}</button>)}</div></div>}
  </div>;
}

function searchParams(keyword: string, status: string, categoryId: string) {
  const params = new URLSearchParams({ q: keyword });
  if (status === "COMPLETED") params.set("progressStatus", status);
  else if (status && status !== "ALL") params.set("status", status);
  if (categoryId) params.set("categoryId", categoryId);
  return params.toString();
}
