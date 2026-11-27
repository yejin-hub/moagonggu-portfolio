"use client";
import { useEffect,useState } from "react";
import { loadCategories,resolveCategoryId,type Category } from "@/lib/categories";

function categoryPath(id:string|undefined|null,categories:Category[]):Category[] {
  const path:Category[]=[];
  const visited=new Set<string>();
  let current=categories.find(category=>category.id===id);
  while(current&&!visited.has(current.id)) {
    visited.add(current.id);
    path.unshift(current);
    const parentId=current.parentId;
    current=categories.find(category=>category.id===parentId);
  }
  return path;
}

export function CategorySelector({value,onChange,disabled=false,filter=false}:{value:string;onChange:(value:string)=>void;disabled?:boolean;filter?:boolean}) {
  const [categories,setCategories]=useState<Category[]>([]);const [error,setError]=useState("");const [retry,setRetry]=useState(0);
  useEffect(()=>{let active=true;setError("");loadCategories().then(value=>{if(active)setCategories(value);}).catch(failure=>{if(active)setError(failure.message);});return()=>{active=false;};},[retry]);
  let selected=value;try{selected=resolveCategoryId(value,categories);}catch{/* Retain legacy labels until options arrive. */}
  const path=categoryPath(selected,categories);
  const root=path[0]?.id||"";const middle=path[1]?.id||"";const leaf=path[2]?.id||"";
  const children=categories.filter(category=>category.parentId===root);
  const grandchildren=categories.filter(category=>category.parentId===middle);
  const input=`${filter?"mt-1 h-10":"mt-2 h-12"} w-full min-w-0 rounded-lg border border-input bg-white px-3 text-sm disabled:bg-muted`;
  return <div className={`grid ${filter?"gap-2":"gap-3"} sm:grid-cols-2`}>
    <label className="min-w-0 text-xs font-semibold">대분류<select aria-label="대분류" disabled={disabled||!!error} className={input} value={root} onChange={event=>onChange(event.target.value)}><option value="">{filter?"전체 카테고리":"미선택 · 분류 미지정"}</option>{categories.filter(category=>!category.parentId).map(category=><option key={category.id} value={category.id}>{category.name}</option>)}</select></label>
    <label className="min-w-0 text-xs font-semibold">소분류<select aria-label="소분류" disabled={disabled||!root||children.length===0||!!error} className={input} value={middle} onChange={event=>onChange(event.target.value||root)}><option value="">{filter?"대분류 전체":"소분류 미선택"}</option>{children.map(category=><option key={category.id} value={category.id}>{category.name}</option>)}</select></label>
    {middle&&grandchildren.length>0&&<label className="min-w-0 text-xs font-semibold">세부 분류<select aria-label="세부 분류" disabled={disabled||!!error} className={input} value={leaf} onChange={event=>onChange(event.target.value||middle)}><option value="">{filter?"소분류 전체":"세부 분류 미선택"}</option>{grandchildren.map(category=><option key={category.id} value={category.id}>{category.name}</option>)}</select></label>}
    {path.length>0&&<p className="text-xs text-neutral-600 sm:col-span-2">선택: {path.map(category=>category.name).join(" › ")}</p>}
    {value&&path.length===0&&<p className="text-xs text-neutral-600 sm:col-span-2">이전 선택: {value} · 목록을 불러온 후 확인해 주세요.</p>}
    {error&&<div role="alert" className="text-xs sm:col-span-2">{error} <button type="button" className="underline" onClick={()=>setRetry(value=>value+1)}>다시 조회</button></div>}
  </div>;
}
export function CategoryLabel({id}:{id?:string|null}) {
  const [categories,setCategories]=useState<Category[]>([]);
  useEffect(()=>{let active=true;if(id)loadCategories().then(value=>{if(active)setCategories(value);}).catch(()=>{});return()=>{active=false;};},[id]);
  const path=categoryPath(id,categories);
  return <span className="text-xs text-neutral-600">{!id?"분류 미지정":path.length?path.map(category=>category.name).join(" › "):"분류 확인 중"}</span>;
}
