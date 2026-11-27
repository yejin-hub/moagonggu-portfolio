import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import ts from "typescript";

const read = path => fs.readFileSync(new URL(`../${path}`, import.meta.url), "utf8");
test("deadline component distinguishes time closure and sold out while updating without reload", () => {
  const source = read("components/RecruitmentDeadline.tsx");
  assert.match(source, /24 \* 60 \* 60 \* 1000/); assert.match(source, /setInterval\(update, 1000\)/);
  assert.match(source, /SOLD_OUT/); assert.match(source, /입금 확인 대기/);
  assert.match(source, /RECRUITMENT_CLOSED/); assert.match(source, /모집 마감/);
  assert.match(source, /Date\.parse\(group\.recruitmentEndsAt\)/);
});
test("catalog and detail reuse the compact deadline component", () => {
  assert.match(read("components/GroupBuyCatalog.tsx"), /RecruitmentDeadline/);
  assert.match(read("components/GroupBuyDetail.tsx"), /RecruitmentDeadline/);
});
test("notification inbox merges types by newest date and exposes read state, deep links, and empty state", () => {
  const source = read("components/NotificationBell.tsx");
  assert.match(source, /Date\.parse\(right\.createdAt\) - Date\.parse\(left\.createdAt\)/);
  assert.match(source, /aria-label="전체 알림"/);
  assert.doesNotMatch(source, /typeOrder|typeLabels|group\.items/);
  assert.match(source, /읽지 않음/); assert.match(source, /새 알림/);
  assert.match(source, /window\.location\.assign\(notification\.targetPath\)/); assert.match(source, /새 알림이 없습니다/);
  assert.match(source, /알림을 불러오는 중입니다/); assert.match(source, /다시 시도/);
});

test("deadline boundary, timezone offsets, and closure reasons match at the exact instant", () => {
  const source = read("components/RecruitmentDeadline.tsx");
  const timeClosed = source.indexOf('end <= now');
  const soldOutFallback = source.indexOf('group.availableQuantity === 0');
  assert.ok(timeClosed >= 0 && soldOutFallback > timeClosed);
  const logic = source.slice(source.indexOf("type DeadlineState"), source.indexOf("export function RecruitmentDeadline"));
  const compiled = ts.transpileModule(logic, {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
  }).outputText;
  const exports = {};
  new Function("exports", compiled)(exports);
  const state = exports.recruitmentDeadlineState;
  const end = Date.parse("2026-10-29T09:00:00+09:00");
  const group = { status: "RECRUITING", progressStatus: "RECRUITING", availableQuantity: 1,
    recruitmentEndsAt: "2026-10-29T09:00:00+09:00" };
  assert.equal(state(group, end - 24 * 60 * 60 * 1000).imminent, true);
  assert.equal(state(group, end - 24 * 60 * 60 * 1000 - 1).imminent, false);
  assert.equal(state(group, Date.parse("2026-10-29T00:00:00Z")).state, "TIME_CLOSED");
  assert.equal(state({ ...group, availableQuantity: 0 }, end - 1).state, "SOLD_OUT");
  assert.equal(state({ ...group, availableQuantity: 0 }, end).state, "TIME_CLOSED");
});
