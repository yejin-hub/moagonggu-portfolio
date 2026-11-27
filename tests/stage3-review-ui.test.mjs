import assert from "node:assert/strict";
import fs from "node:fs";
import test from "node:test";

const read = file => fs.readFileSync(file, "utf8");

test("order detail integrates the mutual review states and server API", () => {
  assert.match(read("components/OrderDetails.tsx"), /<ReviewPanel orderId=\{order\.id\}/);
  const panel = read("components/ReviewPanel.tsx");
  assert.match(panel, /WAITING_FOR_OTHER/);
  assert.match(panel, /DEADLINE_EXPIRED/);
  assert.match(panel, /publishedReviews/);
  assert.match(panel, /backendMutation/);
  assert.match(panel, /maxLength=\{1000\}/);
});

test("review UI reuses the shared review card and mint design tokens", () => {
  const panel = read("components/ReviewPanel.tsx");
  assert.match(panel, /ReviewCard/);
  assert.match(panel, /bg-secondary/);
  assert.match(panel, /text-brand-strong/);
  assert.doesNotMatch(panel, /#[0-9a-fA-F]{6}/);
});

test("order detail shows review only for completed orders and explains earlier states", () => {
  const detail = read("components/OrderDetails.tsx");
  assert.match(detail, /order\.status === "COMPLETED"\s*\? <ReviewPanel orderId=\{order\.id\} key=\{shipment\?\.receiptConfirmedAt \?\? "unconfirmed"\}/);
  assert.match(detail, /상호 리뷰는 거래 완료 후 작성하고 확인할 수 있습니다/);
  const panel = read("components/ReviewPanel.tsx");
  assert.match(panel, /response\.status === 409/);
  assert.match(panel, /참여자의 수령 확인이 완료된 후/);
});

test("receipt confirmation opens the review area and unsubmitted visitors see guidance", () => {
  const detail = read("components/OrderDetails.tsx");
  assert.match(detail, /setJustConfirmedReceipt\(true\)/);
  assert.match(detail, /detailsRef\.current\.open = true/);
  assert.match(detail, /reviewRef\.current\?\.scrollIntoView/);
  assert.match(detail, /shipment\?\.receiptConfirmedAt/);
  const panel = read("components/ReviewPanel.tsx");
  assert.match(panel, /data\.myDirection === "PARTICIPANT_TO_LEADER" && data\.canSubmit && !data\.submitted/);
  assert.match(panel, /수령 확인을 마쳤습니다\. 아래에서 공구장 리뷰를 작성해 주세요/);
  assert.match(panel, /setData\(await response\.json\(\) as ReviewStatus\)/);
  assert.match(panel, /data\.publishedReviews\.length > 0/);
});
