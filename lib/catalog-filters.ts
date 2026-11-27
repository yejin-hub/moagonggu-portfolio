export type CatalogFilters={q:string;status:string;categoryId:string;page:number;sort:"latest"|"popular"};
export function parseCatalogFilters(search:string):CatalogFilters {
  const params=new URLSearchParams(search);const page=Number(params.get("page")||"0");const status=params.get("status");
  const progressStatus=params.get("progressStatus");
  return {q:(params.get("q")||"").slice(0,200),status:params.get("view")==="all"?"ALL":progressStatus==="COMPLETED"?"COMPLETED":["RECRUITING","FULL","CLOSED"].includes(status||"")?status!:"RECRUITING",categoryId:params.get("categoryId")||"",page:Number.isSafeInteger(page)&&page>=0?page:0,sort:params.get("sort")==="popular"?"popular":"latest"};
}
export function catalogQuery(filters:CatalogFilters) {
  const params=new URLSearchParams({page:String(filters.page),size:"12",q:filters.q});
  if(filters.status==="ALL")params.set("view","all");else if(filters.status==="COMPLETED")params.set("progressStatus","COMPLETED");else params.set("status",filters.status||"RECRUITING");if(filters.categoryId)params.set("categoryId",filters.categoryId);
  if(filters.sort==="popular")params.set("sort","popular");
  return params.toString();
}
