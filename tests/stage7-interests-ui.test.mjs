import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";

const read = path => fs.readFileSync(new URL(`../${path}`, import.meta.url), "utf8");

test("catalog and detail expose real favorite controls and detail records recent views", () => {
  assert.match(read("components/GroupBuyCatalog.tsx"), /FavoriteButton/);
  const detail = read("components/GroupBuyDetail.tsx");
  assert.match(detail, /FavoriteButton/);
  assert.match(detail, /recent-group-views/);
  assert.match(detail, /getMemberSession/);
});

test("public host profile supports follow and mypage exposes all interest lists", () => {
  assert.match(read("components/PublicProfile.tsx"), /FollowButton/);
  const dashboard = read("components/InterestDashboard.tsx");
  assert.match(dashboard, /favorites/);
  assert.match(dashboard, /follows/);
  assert.match(dashboard, /recent-group-views/);
  assert.match(dashboard, /전체 삭제/);
  assert.match(read("components/MyPageShell.tsx"), /\/mypage\/interests/);
});

test("anonymous favorite and follow actions display login guidance", () => {
  assert.match(read("components/FavoriteButton.tsx"), /로그인 후 이용/);
  assert.match(read("components/FollowButton.tsx"), /로그인 후 이용/);
});
