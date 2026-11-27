import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import test from "node:test";

const read = (file) => fs.readFileSync(path.resolve(file), "utf8");

test("main catalog uses live states and service-level loading and empty views", () => {
  const source = read("components/GroupBuyCatalog.tsx");
  assert.match(source, /readGroups/);
  assert.match(source, /<Skeleton/);
  assert.match(source, /<EmptyState/);
  assert.match(source, /progressStatusLabels/);
  assert.match(source, /grid-cols-2[^\n]*md:grid-cols-3[^\n]*xl:grid-cols-4/);
  assert.match(source, /aspect-square/);
  assert.doesNotMatch(source, /상품·가격 확인/);
});

test("catalog defaults to recruiting and keeps explicit all-state browsing", () => {
  const source = read("components/GroupBuyCatalog.tsx");
  const filters = read("lib/catalog-filters.ts");
  assert.match(source, /useState\("RECRUITING"\)/);
  assert.match(source, /value="ALL">모든 상태/);
  assert.match(source, /value="COMPLETED">공구 완료/);
  assert.doesNotMatch(source, /value="CANCELLED">취소/);
  assert.match(filters, /get\("view"\)===\"all\"\?\"ALL\"/);
  assert.match(filters, /status\|\|\"RECRUITING\"/);
  assert.match(filters, /progressStatus==="COMPLETED"\?"COMPLETED"/);
  assert.match(filters, /params\.set\("progressStatus","COMPLETED"\)/);
});

test("public catalog filtering excludes cancelled groups and uses completed transaction state", () => {
  const service = read("backend/src/main/java/com/moagonggu/backend/groupbuy/GroupBuyService.java");
  assert.match(service, /cb\.notEqual\(root\.get\("status"\), GroupBuyStatus\.CANCELLED\)/);
  assert.match(service, /recruitment\.inspect\(group\)\.progress\(\) == progressStatus/);
  assert.match(service, /root\.get\("status"\)\.in\(GroupBuyStatus\.FULL, GroupBuyStatus\.CLOSED\)/);
  assert.match(read("components/SearchDiscovery.tsx"), /params\.set\("progressStatus", status\)/);
});

test("catalog keeps category filters and server-provided remaining quantities without quick navigation", () => {
  const categories = read("components/CategorySelector.tsx");
  const catalog = read("components/GroupBuyCatalog.tsx");
  assert.match(categories, /aria-label="대분류"/);
  assert.match(categories, /aria-label="소분류"/);
  assert.match(categories, /onChange\(event\.target\.value\|\|root\)/);
  assert.doesNotMatch(categories, /분야별 빠른 탐색|quickCategories|아이돌|캐릭터/);
  assert.match(catalog, /typeof group\.availableQuantity === "number"/);
  assert.match(catalog, /남은 모집 가능 수량 \{group\.availableQuantity\}개/);
});

test("group detail keeps real stock rules and a mobile primary action", () => {
  const source = read("components/GroupBuyDetail.tsx");
  assert.match(source, /stockQuantity - product\.reservedQuantity/);
  assert.match(source, /모집 가능 \{available\}개 · 입금 확정 \{product\.confirmedQuantity \?\? 0\}개/);
  assert.match(source, /fixed inset-x-4 bottom-4/);
  assert.match(source, /existing\.status!=="CANCELLED"/);
});

test("checkout preserves two-step confirmation and idempotent submission", () => {
  const source = read("components/OrderCheckout.tsx");
  assert.match(source, /if \(!confirming\)/);
  assert.match(source, /crypto\.randomUUID/);
  assert.match(source, /확인하고 주문 접수하기/);
});

test("mypage and host management separate user and operational navigation", () => {
  assert.match(read("components/MyPageShell.tsx"), /aria-label="마이페이지 메뉴"/);
  assert.match(read("components/HostManagementNav.tsx"), /aria-label="공구 관리 단계"/);
  assert.match(read("components/HostManagementSummary.tsx"), /지금 확인하거나 처리해야 할 항목/);
});

test("host progress distinguishes completed trades from having no pending work", () => {
  const summary = read("components/HostManagementSummary.tsx");
  assert.match(summary, /canDeliver\|\|s\.canCompleteTransaction/);
  assert.match(summary, /현재 처리 대기 없음/);
  assert.match(summary, /현재 유효 주문은 모두 거래 완료 상태입니다/);
  assert.match(summary, /공구 모집 상태와는 별도로 집계됩니다/);
  assert.doesNotMatch(summary, /완료 점검/);
  assert.match(read("components/HostShipmentManagement.tsx"), /거래 완료 반영/);
});

test("order and shipment screens render state from existing server contracts", () => {
  assert.match(read("components/OrderProgress.tsx"), /shipment\?\.status/);
  const shipment = read("components/HostShipmentManagement.tsx");
  assert.match(shipment, /secondPaymentEligible/);
  assert.match(shipment, /trackingLink/);
  assert.match(shipment, /배송 완료 처리/);
});
