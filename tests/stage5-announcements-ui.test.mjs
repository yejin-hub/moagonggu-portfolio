import assert from "node:assert/strict";
import fs from "node:fs";
import test from "node:test";

const read = file => fs.readFileSync(file, "utf8");

test("group detail and host management reuse the announcement panel", () => {
  assert.match(read("components/GroupBuyDetail.tsx"), /<AnnouncementPanel groupId=\{id\}/);
  assert.match(read("app/mypage/hosted/[groupBuyId]/announcements/page.tsx"), /<AnnouncementPanel groupId=\{groupBuyId\} management/);
  assert.match(read("components/HostManagementNav.tsx"), /announcements.*공지사항/);
});

test("announcement panel supports create edit delete and notification deep-link anchors", () => {
  const source = read("components/AnnouncementPanel.tsx");
  assert.match(source, /backendMutation/);
  assert.match(source, /method: editing \? "PUT" : "POST"/);
  assert.match(source, /method: "DELETE"/);
  assert.match(source, /id=\{`announcement-\$\{item\.id\}`\}/);
  assert.match(source, /formatDate\(item\.createdAt\)/);
  assert.match(source, /bg-secondary/);
});

test("announcement previews show recent items, link to management, and stay below participant actions", () => {
  const panel = read("components/AnnouncementPanel.tsx");
  assert.match(panel, /preview\?: boolean/);
  assert.match(panel, /\.sort\(\(left, right\) => Date\.parse\(right\.createdAt\) - Date\.parse\(left\.createdAt\)\)/);
  assert.match(panel, /\.slice\(0, 2\)/);
  assert.match(panel, /href=\{`\/mypage\/hosted\/\$\{encodeURIComponent\(groupId\)\}\/announcements`\}[^>]*>공지 작성/);
  assert.match(panel, /href=\{`\/group-buys\/\$\{encodeURIComponent\(groupId\)\}#announcements`\}/);
  assert.match(read("components/HostManagementSummary.tsx"), /<AnnouncementPanel groupId=\{groupId\} management preview/);
  const orderDetails = read("components/OrderDetails.tsx");
  assert.match(orderDetails, /<AnnouncementPanel groupId=\{order\.groupBuyId\} preview/);
  assert.ok(orderDetails.indexOf("<PaymentNotice order={order} />") < orderDetails.indexOf("<AnnouncementPanel groupId={order.groupBuyId} preview"));
  assert.ok(orderDetails.indexOf('<ParticipantSecondPayment orderId={order.id} />') < orderDetails.indexOf("<AnnouncementPanel groupId={order.groupBuyId} preview"));
});
