import assert from "node:assert/strict";
import fs from "node:fs";
import test from "node:test";

const read = file => fs.readFileSync(file, "utf8");

test("host profile displays trust separately from average review rating", () => {
  const source = read("components/PublicProfile.tsx");
  assert.match(source, /TrustGauge/);
  assert.match(source, /trustDataSufficient/);
  assert.match(source, /completedTransactionCount/);
  assert.match(source, /averageReviewRating/);
  assert.match(source, /평균 리뷰 평점/);
  assert.match(source, /정상 완료 거래가 5건 이상/);
});

test("host profile reuses review cards and explains the weighted calculation", () => {
  const source = read("components/PublicProfile.tsx");
  assert.match(source, /ReviewCard/);
  assert.match(source, /이행 기록 70%/);
  assert.match(source, /참여자 리뷰 품질 30%/);
  assert.match(source, /취소·환불 주문/);
});

test("group detail retains a real link to the host profile", () => {
  assert.match(read("components/GroupBuyDetail.tsx"), /href=\{`\/profiles\/\$\{encodeURIComponent\(data\.leaderId\)\}`\}/);
});
