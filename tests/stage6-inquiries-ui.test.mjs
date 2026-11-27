import assert from "node:assert/strict";
import fs from "node:fs";
import test from "node:test";

const read = file => fs.readFileSync(file, "utf8");

test("participant order detail integrates private order inquiries", () => {
  assert.match(read("components/OrderDetails.tsx"), /<OrderInquiryPanel orderId=\{order\.id\}/);
  const source = read("components/OrderInquiryPanel.tsx");
  assert.match(source, /이 주문의 참여자와 공구장만/);
  assert.match(source, /답변 대기/);
  assert.match(source, /답변 완료/);
  assert.match(source, /messages\.map/);
  assert.match(source, /formatDate\(message\.createdAt\)/);
});

test("host inquiry management shows unanswered count order links and real answer API", () => {
  const host = read("components/HostInquiryManagement.tsx");
  const thread = read("components/OrderInquiryPanel.tsx");
  assert.match(host, /unansweredCount/);
  assert.match(host, /showOrder/);
  assert.match(thread, /\/answer/);
  assert.match(thread, /주문 상세 확인/);
  assert.match(read("components/HostManagementNav.tsx"), /inquiries.*1:1 문의/);
});

test("order detail keeps 1:1 inquiry in a closed disclosure that users can expand", () => {
  const detail = read("components/OrderDetails.tsx");
  assert.match(detail, /<details(?![^>]*\bopen\b)[^>]*>\s*<summary[^>]*>1:1 문의<\/summary>\s*<OrderInquiryPanel orderId=\{order\.id\} \/>\s*<\/details>/);
});
