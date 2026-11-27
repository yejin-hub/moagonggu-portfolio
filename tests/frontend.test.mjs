import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import vm from "node:vm";
import { createRequire } from "node:module";
import ts from "typescript";
import React from "react";
import { renderToStaticMarkup } from "react-dom/server";

// Transpile the actual modules in memory; no extra test dependencies or build artifacts.
function load(file, mocks = {}, globals = {}) {
  const filename = path.resolve(file);
  const compiledModule = { exports: {} };
  const require = createRequire(filename);
  const code = ts.transpileModule(fs.readFileSync(filename, "utf8"), {
    compilerOptions: { module: ts.ModuleKind.CommonJS, jsx: ts.JsxEmit.ReactJSX, target: ts.ScriptTarget.ES2020 },
  }).outputText;
  vm.runInNewContext(code, {
    module: compiledModule, exports: compiledModule.exports, URLSearchParams, AbortController, console, process, ...globals,
    require: name => {
      if(name in mocks)return mocks[name];
      if(name.startsWith("@/")){const base=name.slice(2);const file=[`${base}.ts`,`${base}.tsx`].find(value=>fs.existsSync(value));if(file)return load(file,mocks,globals);}
      return require(name);
    },
  }, { filename });
  return compiledModule.exports;
}
const { buildGroupRequest } = load("lib/group-buy-draft.ts");
const product = { name: "Product", price: "12.50", quantity: "2" };
const build = (products = [product], starts = "2099-01-01T12:00", ends = "2099-01-02T12:00") =>
  buildGroupRequest("Title", "Description", starts, ends, products, 0);

test("registration DTO preserves decimals and converts Korea time to UTC without a leader ID", () => {
  const body = build();
  assert.equal(body.recruitmentStartsAt, "2099-01-01T03:00:00.000Z");
  assert.equal(body.products[0].unitPrice, "12.50");
  assert.equal(body.products[0].stockQuantity, 2);
  assert.equal(body.type, "ORDER");
  assert.equal("leaderId" in body, false);
  assert.equal("slotCode" in body.products[0], false);
});
test("price, quantity, dates and empty products are rejected; legacy slot fields cannot change new requests", () => {
  for (const price of ["-1", "1.001", "10000000000", "", "NaN"]) assert.throws(() => build([{ ...product, price }]));
  for (const quantity of ["0", "1.5", "2147483648", ""]) assert.throws(() => build([{ ...product, quantity }]));
  assert.throws(() => build([]));
  assert.throws(() => build([product], "", ""));
  assert.throws(() => build([product], "2099-01-02T12:00", "2099-01-01T12:00"));
  assert.throws(() => buildGroupRequest("Title", "", "2000-01-01T00:00", "2000-01-02T00:00", [product]));
  const body = build([{ ...product, slotCode: "A" }]);
  assert.equal(body.type, "ORDER");
  assert.equal(body.products[0].stockQuantity, 2);
  assert.equal("slotCode" in body.products[0], false);
});

function renderMember(states) {
  let index = 0;
  const { MemberAuth } = load("components/MemberAuth.tsx", {
    react: { ...React, useState: () => [states[index++], () => {}], useEffect: () => {} },
    "@/lib/backend-auth": {},
    "@/components/NotificationBell": { NotificationBell: () => null },
    "next/link": { default: ({ children, ...props }) => React.createElement("a", props, children) },
  });
  return renderToStaticMarkup(React.createElement(MemberAuth));
}
test("header hides private menus for anonymous and loading states", () => {
  const anonymous = renderMember([{ authenticated: false }, true, "", false]);
  assert.match(anonymous, /href="\/auth\/login"/);
  assert.match(anonymous, /href="\/auth\/sign-up"/);
  assert.doesNotMatch(anonymous, /href="\/mypage"|href="\/group-buys\/new"/);
  const loading = renderMember([null, false, "", false]);
  assert.match(loading, /role="status"/);
  assert.doesNotMatch(loading, /href=/);
});
test("authenticated header shows private links, nickname and logout", () => {
  const html = renderMember([{ authenticated: true, user: { displayName: "Member", nicknameConfigured: true } }, true, "", false]);
  assert.match(html, /href="\/mypage"/); assert.match(html, /href="\/group-buys\/new"/);
  assert.match(html, /Member/); assert.match(html, /로그아웃/);
  assert.doesNotMatch(html, /href="\/auth\/login"/);
});
test("provider labels come from the current session and disappear with anonymous state", () => {
  for (const [loginProvider, label] of [["kakao", "카카오 로그인"], ["naver", "네이버 로그인"], ["email", "이메일 로그인"]]) {
    const html = renderMember([{ authenticated: true, loginProvider, user: { displayName: "Member", nicknameConfigured: true } }, true, "", false]);
    assert.ok(html.includes(`[${label}]`));
  }
  assert.doesNotMatch(renderMember([{ authenticated: false }, true, "", false]), /\[(카카오|네이버|이메일) 로그인\]/);
});
test("protected routes redirect anonymous users with the original path and never render content while loading", async () => {
  const effects = []; let destination;
  const { RequireMember } = load("components/RequireMember.tsx", {
    react: { ...React, useState: () => ["loading", () => {}], useEffect: fn => effects.push(fn) },
    "@/lib/backend-auth": { getMemberSession: async () => ({ authenticated: false }) },
  }, { window: { location: { pathname: "/group-buys/new", search: "?from=home", hash: "", replace: value => { destination = value; } } } });
  const html = renderToStaticMarkup(React.createElement(RequireMember, null, "PRIVATE CONTENT"));
  assert.doesNotMatch(html, /PRIVATE CONTENT/);
  effects[0](); await Promise.resolve(); await Promise.resolve();
  assert.equal(destination, "/auth/login?returnTo=%2Fgroup-buys%2Fnew%3Ffrom%3Dhome");
});
test("creation uses the existing session and a fresh CSRF token", async () => {
  const calls = [];
  const api = load("lib/backend-auth.ts", {}, { process: { env: {} }, Headers, fetch: async (url, init) => {
    calls.push({ url, init });
    return calls.length === 1 ? { ok: true, json: async () => ({ headerName: "X-CSRF-TOKEN", token: "test-token" }) } : { ok: true, status: 201 };
  } });
  await api.createGroupBuy(build());
  assert.match(calls[0].url, /\/api\/auth\/csrf$/);
  assert.match(calls[1].url, /\/api\/group-buys$/);
  assert.equal(calls[1].init.credentials, "include");
  assert.equal(calls[1].init.headers.get("X-CSRF-TOKEN"), "test-token");
  assert.equal(JSON.parse(calls[1].init.body).products[0].stockQuantity, 2);
});
test("a failed CSRF token fetch prevents registration", async () => {
  let count = 0;
  const api = load("lib/backend-auth.ts", {}, { process: { env: {} }, Headers, fetch: async () => { count++; return { ok: false }; } });
  await assert.rejects(api.createGroupBuy(build())); assert.equal(count, 1);
});
test("management updates and deletes use session-bound CSRF and the correct HTTP methods", async () => {
  const calls = [];
  const api = load("lib/backend-auth.ts", {}, { process: { env: {} }, Headers, fetch: async (url, init) => {
    calls.push({ url, init });
    return calls.length % 2 === 1
      ? { ok: true, json: async () => ({ headerName: "X-CSRF-TOKEN", token: `token-${calls.length}` }) }
      : { ok: true, status: 204 };
  } });
  await api.updateGroupBuy("group-id", {
    title: "Updated", type: "ORDER", recruitmentStartsAt: "2099-01-01T00:00:00Z",
    recruitmentEndsAt: "2099-02-01T00:00:00Z", products: [],
  });
  await api.deleteGroupBuy("group-id");
  assert.equal(calls[1].init.method, "PUT");
  assert.equal(calls[3].init.method, "DELETE");
  assert.equal(calls[1].init.headers.get("X-CSRF-TOKEN"), "token-1");
  assert.equal(calls[3].init.headers.get("X-CSRF-TOKEN"), "token-3");
  assert.equal(calls[1].init.credentials, "include");
  assert.match(calls[1].url, /\/api\/group-buys\/group-id$/);
});
test("first-payment order submission sends only selected products through the CSRF mutation helper", async () => {
  let call;
  const { createGroupBuyOrder } = load("lib/group-buy-api.ts", {
    "@/lib/backend-auth": {
      backendUrl: "http://localhost:8080",
      backendMutation: async (path, init) => { call = { path, init }; return { ok: true }; },
    },
  });
  const items = [{ productId: "product-1", quantity: 2 }, { productId: "product-2", quantity: 1 }];
  await createGroupBuyOrder("group-1", items, "request-key");
  assert.equal(call.path, "/api/group-buys/group-1/orders");
  assert.equal(JSON.parse(call.init.body).items.length, 2);
  assert.equal(JSON.parse(call.init.body).items[0].quantity, 2);
  assert.equal(JSON.parse(call.init.body).requestKey, "request-key");
  assert.equal("recipientName" in JSON.parse(call.init.body), false);
  assert.equal(call.init.headers["Content-Type"], "application/json");
});
test("catalog sends search, page and filters to the real list API contract", async () => {
  const effects = []; let request; let index = 0;
  const states = ["test", "test", "RECRUITING", 2, "popular", null, true, "", 0,"game-pokemon",true];
  const { GroupBuyCatalog } = load("components/GroupBuyCatalog.tsx", {
    "@/components/CategorySelector":{CategorySelector:()=>null,CategoryLabel:()=>null},
    "@/components/SearchDiscovery":{SearchDiscovery:()=>React.createElement("input",{type:"search"})},
    react: { ...React, useState: () => [states[index++], () => {}], useEffect: fn => effects.push(fn) },
    "@/lib/group-buy-api": {
      ...load("lib/group-buy-api.ts", { "@/lib/backend-auth": { backendUrl: "http://localhost:8080" } }),
      readGroups: async value => { request = value; return { json: async () => ({ content: [] }) }; },
    },
  });
  const html = renderToStaticMarkup(React.createElement(GroupBuyCatalog));
  assert.doesNotMatch(html, /<select[^>]*value="(?:SLOT|ORDER)"|value="SLOT"|value="ORDER"/);
  assert.match(html, /type="search"/);
  effects[1](); await Promise.resolve();
  const params = new URLSearchParams(request.slice(1));
  assert.equal(params.get("q"), "test"); assert.equal(params.get("page"), "2");
  assert.equal(params.has("type"), false); assert.equal(params.get("status"), "RECRUITING");
  assert.equal(params.get("categoryId"),"game-pokemon");
  assert.equal(params.get("sort"),"popular");
});
test("detail API reports missing records and network errors instead of fake data", async () => {
  const missing = load("lib/group-buy-api.ts", { "@/lib/backend-auth": { backendUrl: "http://localhost:8080" } }, { fetch: async () => ({ ok: false, status: 404 }) });
  await assert.rejects(missing.readGroups("/missing"), /공구를 찾을 수 없습니다/);
  const offline = load("lib/group-buy-api.ts", { "@/lib/backend-auth": { backendUrl: "http://localhost:8080" } }, { fetch: async () => { throw new Error("offline"); } });
  await assert.rejects(offline.readGroups(""), /offline/);
});
test("the local preview route renders order details without auth UI or legacy slot terminology", () => {
  const preview = {
    title: "Test group", category: "hidden category", description: "Details to display",
    coverImage: "https://images.example/cover.png", starts: "2026-11-01 10:00", ends: "2026-11-02 10:00",
    type: "SLOT", items: [{ id: 1, name: "Item", price: "12000", image: "https://images.example/item.png", quantity: "3", slotCode: "legacy" }],
  };
  function renderPreview(value) {
    let authHeaderRendered = false;
    const Page = load("components/GroupBuyPreviewPage.tsx", {
      react: { ...React, useState: () => [value, () => {}], useEffect: () => {} },
      "next/image": { default: props => React.createElement("img", { src: props.src, alt: props.alt, className: props.className }) },
      "next/link": { default: ({ children, ...props }) => React.createElement("a", props, children) },
      "@/components/SiteHeader": { default: () => { authHeaderRendered = true; return React.createElement("div", null, "로그인 회원가입"); } },
      "@/lib/group-buy-preview": { cancelPreviewCleanup: () => {}, schedulePreviewCleanup: () => {}, getGroupBuyPreview: () => value },
    }).default;
    const Route = load("app/group-buys/preview/page.tsx", {
      "@/components/GroupBuyPreviewPage": { default: Page },
    }).default;
    return { html: renderToStaticMarkup(React.createElement(Route)), authHeaderRendered: () => authHeaderRendered };
  }
  const rendered = renderPreview(preview);
  const html = rendered.html;
  assert.match(html, /Test group/);
  assert.match(html, /Details to display/);
  assert.match(html, /12,000/);
  assert.match(html, /수량 3/);
  assert.match(html, /2026-11-01 10:00/);
  assert.match(html, /src="https:\/\/images\.example\/cover\.png"/);
  assert.match(html, /src="https:\/\/images\.example\/item\.png"/);
  assert.doesNotMatch(html, /로그인|회원가입|hidden category|슬롯|legacy/);
  assert.equal(rendered.authHeaderRendered(), false);
  const empty = renderPreview({ ...preview, coverImage: null, items: [{ ...preview.items[0], image: null }] }).html;
  assert.match(empty, /대표 이미지가 없습니다/);
  assert.doesNotMatch(empty, /images\.example/);
});
test("authenticated protected content renders only after the session check", () => {
  const { RequireMember } = load("components/RequireMember.tsx", {
    react: { ...React, useState: () => ["ready", () => {}], useEffect: () => {} },
    "@/lib/backend-auth": {},
  });
  assert.match(renderToStaticMarkup(React.createElement(RequireMember, null, "PRIVATE CONTENT")), /PRIVATE CONTENT/);
});
test("unconfigured members are redirected to setup with their original destination", async () => {
  const effects = []; let destination;
  const { RequireMember } = load("components/RequireMember.tsx", {
    react: { ...React, useState: () => ["loading", () => {}], useEffect: fn => effects.push(fn) },
    "@/lib/backend-auth": { getMemberSession: async () => ({ authenticated: true, user: { nicknameConfigured: false } }) },
  }, { window: { location: { pathname: "/group-buys/new", search: "", hash: "", replace: value => { destination = value; } } } });
  renderToStaticMarkup(React.createElement(RequireMember, null, "PRIVATE"));
  effects[0](); await Promise.resolve();
  assert.equal(destination, "/auth/setup-nickname?returnTo=%2Fgroup-buys%2Fnew");
});
test("submission identity survives reload, changes with content, and is not restored for another member", () => {
  const values = new Map(); let counter = 0;
  const globals = { sessionStorage: { getItem: key => values.get(key), setItem: (key, value) => values.set(key, value) }, crypto: { randomUUID: () => `key-${++counter}` } };
  let helper = load("lib/group-submission.ts", {}, globals);
  const first = helper.keepSubmission("owner", build(), undefined, []);
  helper = load("lib/group-submission.ts", {}, globals);
  const retry = helper.keepSubmission("owner", build(), undefined, []);
  assert.equal(first.submissionKey, retry.submissionKey);
  assert.equal(helper.pendingSubmission("different-owner"), null);
  assert.notEqual(helper.keepSubmission("owner", { ...build(), title: "changed" }, undefined, []).submissionKey, first.submissionKey);
});

function findElement(element, tag) {
  if (!element || typeof element !== "object") return undefined;
  if (element.type === tag) return element;
  for (const child of React.Children.toArray(element.props?.children)) {
    const found = findElement(child, tag); if (found) return found;
  }
}
function registrationHarness(response, uploadFailure = false) {
  let index = 0; let calls = 0; const destinations = []; const errors = [];
  const states = [
    "Title", "", "Description", "DOMESTIC", "", "Test Bank", "0000000000", "Test User",
    "2099-01-01T12:00", "2099-01-02T12:00", false, "", null,
    [{ id: 1, ...product, image: null }],
  ];
  const Page = load("app/group-buys/new/page.tsx", {
    "@/components/CategorySelector":{CategorySelector:()=>null},
    react: { ...React, useState: () => { const i = index++; return [states[i], value => { if (i === 11) errors.push(value); }]; }, useRef: value => ({ current: value }), useEffect: () => {} },
    "next/navigation": { useRouter: () => ({ replace: value => destinations.push(value), push: value => destinations.push(value) }) },
    "@/components/SiteHeader": { default: () => null },
    "@/lib/group-buys": { categories: [] },
    "@/lib/group-buy-draft": { buildGroupRequest },
    "@/lib/group-submission": { keepSubmission: (_owner, request) => request },
    "@/lib/group-buy-preview": { uploadGroupImage: async () => { if (uploadFailure) throw new Error("upload failed"); }, clearGroupBuyPreview: () => {} },
    "@/lib/backend-auth": { getMemberSession: async () => ({ authenticated: true, user: { id: "owner" } }), createGroupBuy: async () => { calls++; return response; } },
  }, { sessionStorage: { setItem: () => {} } }).default;
  const form = findElement(Page(), "form");
  return { submit: () => form.props.onSubmit({ preventDefault: () => {} }), destinations, errors, calls: () => calls };
}
test("registration redirects only after successful DB response and prevents duplicate clicks", async () => {
  const harness = registrationHarness({ ok: true, json: async () => ({ groupBuy: { id: "created-id" } }) });
  harness.submit(); harness.submit(); await new Promise(setImmediate);
  assert.equal(harness.calls(), 1); assert.deepEqual(harness.destinations, ["/group-buys/created-id"]);
});
test("failed registration and upload do not redirect or report success", async () => {
  for (const uploadFailure of [false, true]) {
    const harness = registrationHarness({ ok: false, status: 500 }, uploadFailure);
    harness.submit(); await new Promise(setImmediate);
    assert.deepEqual(harness.destinations, []); assert.ok(harness.errors.some(Boolean));
    assert.equal(harness.calls(), uploadFailure ? 0 : 1);
  }
});

const basicUiMocks = {
  "next/link": { default: ({ children, ...props }) => React.createElement("a", props, children) },
  "next/navigation": { usePathname: () => "/mypage" },
  "next/image": { default: props => React.createElement("img", { src: props.src, alt: props.alt, className: props.className, width: props.width, height: props.height }) },
  "@/components/SiteHeader": { default: () => null },
  "@/lib/backend-auth": { backendUrl: "http://localhost:8080" },
};
const paymentFixture = { bankName: "Test bank", accountNumber: "0000000000", accountHolder: "Holder", deadline: "2099-01-02T00:00:00Z" };
const orderFixture = { id: "order-a", groupBuyId: "group-a", groupBuyTitle: "Private group", leaderId: "leader-a", coverImageUrl: "https://example.com/cover.png", status: "PENDING", totalAmount: 9999999999.99, createdAt: "2026-10-23T00:00:00Z", items: [{ productId: "p", name: "Long product name", imageUrl: "https://example.com/item.png", quantity: 2, unitPrice: 10, totalAmount: 20 }], shippingAddress: { recipientName: "TEST RECIPIENT", recipientPhone: "00000000000", postalCode: "00000", addressLine1: "TEST ADDRESS", addressLine2: "" }, payment: paymentFixture };

test("payment notice shows snapshot, deadline, manual handling and safe profile links", () => {
  const { PaymentNotice } = load("components/PaymentNotice.tsx", {
    ...basicUiMocks, react: { ...React, useState: () => ["", () => {}] },
    "@/lib/group-buy-api": { formatDate: value => value },
  });
  const html = renderToStaticMarkup(React.createElement(PaymentNotice, { order: orderFixture }));
  assert.match(html, /0000000000/); assert.match(html, /2099-01-02/); assert.match(html, /계좌번호 복사/);
  assert.match(html, /수동으로/); assert.match(html, /자동 환불되지/); assert.match(html, /\/profiles\/leader-a/);
  assert.match(html, /https:\/\/thecheat.co.kr\//); assert.doesNotMatch(html, /thecheat.co.kr\/[^"<]*0000000000/);
  const legacy = renderToStaticMarkup(React.createElement(PaymentNotice, { order: { ...orderFixture, payment: null } }));
  assert.match(legacy, /기록이 없습니다/); assert.doesNotMatch(legacy, /0000000000/);
  const confirmed=renderToStaticMarkup(React.createElement(PaymentNotice,{order:{...orderFixture,status:"CONFIRMED"}}));
  assert.match(confirmed,/추가 입금하지/);assert.doesNotMatch(confirmed,/>계좌번호 복사</);
  assert.equal(renderToStaticMarkup(React.createElement(PaymentNotice,{order:{...orderFixture,status:"CANCELLED"}})),"");
});

test("order thumbnails use preserved image or a stable fallback including image failures", () => {
  const { OrderThumbnail } = load("components/OrderThumbnail.tsx", { ...basicUiMocks, react: { ...React, useState: () => [false, () => {}] } });
  const html = renderToStaticMarkup(React.createElement(OrderThumbnail, { src: "https://example.com/snapshot.png", name: "Original" }));
  assert.match(html, /snapshot.png/); assert.match(html, /alt="Original"/);
  assert.match(renderToStaticMarkup(React.createElement(OrderThumbnail, { src: null, name: "Missing" })), /이미지 없음/);
  const failed = load("components/OrderThumbnail.tsx", { ...basicUiMocks, react: { ...React, useState: () => [true, () => {}] } }).OrderThumbnail;
  assert.match(renderToStaticMarkup(React.createElement(failed, { src: "https://example.com/gone.png", name: "Gone" })), /이미지 없음/);
});

test("unified mypage keeps every order ID and hides private orders for anonymous sessions", () => {
  function render(authenticated) {
    let index = 0;
    const values = [{ session: { authenticated, user: { id: "member", displayName: "Name" } }, created: [], orders: [orderFixture, { ...orderFixture, id: "order-b" }, { ...orderFixture, id: "cancelled-order", status: "CANCELLED" }], loading: false, error: null }, null, ""];
    const { MyPageData } = load("components/MyPageData.tsx", {
      ...basicUiMocks, "@/components/BankTransferManagement": { BankTransferManagement: () => null },
      react: { ...React, useState: () => [values[index++], () => {}], useEffect: () => {} },
    });
    return renderToStaticMarkup(React.createElement(MyPageData,{view:"orders"}));
  }
  const html = render(true);
  assert.match(html, /내가 참여한 공구 \/ 내 주문/); assert.match(html, /입금 대기/);
  assert.equal((html.match(/href="\/mypage\/orders\/order-a"/g) || []).length, 2);
  assert.equal((html.match(/href="\/mypage\/orders\/order-b"/g) || []).length, 2);
  assert.equal((html.match(/href="\/mypage\/orders\/cancelled-order"/g) || []).length, 2);
  assert.equal((html.match(/<li /g) || []).length, 3);
  assert.doesNotMatch(html, /id="participating"/); assert.match(html, /cover.png/);
  assert.doesNotMatch(render(false), /Private group|\/mypage\/orders\/order-[ab]/);
});

test("mypage shows only published reviews received by the signed-in member", async () => {
  const effects = [];
  let latestData;
  const profile = {
    id: "member-id", nickname: "Moagong", joinedAt: "2026-01-01T00:00:00Z", groupBuyCount: 1, groupBuys: [],
    trustScore: 82, trustDataSufficient: true, completedTransactionCount: 6, deliveryEvidenceCount: 6,
    publicReviewCount: 1, averageReviewRating: 4.5,
    reviews: [{ id: "host-review", groupBuyTitle: "Hosted group", authorNickname: "Participant",
      rating: 5, content: "Received as host", createdAt: "2026-10-25T00:00:00Z" }],
  };
  const orders = [
    { ...orderFixture, id: "reviewed-order", groupBuyTitle: "Participated group", status: "COMPLETED" },
    { ...orderFixture, id: "not-confirmed-order", status: "COMPLETED" },
  ];
  const fetch = async url => {
    if (url.endsWith("/api/me/group-buys/created")) return { ok: true, json: async () => [] };
    if (url.endsWith("/api/me/orders")) return { ok: true, json: async () => orders };
    if (url.endsWith("/api/profiles/member-id")) return { ok: true, json: async () => profile };
    if (url.endsWith("/reviewed-order/reviews")) return {
      ok: true,
      json: async () => ({
        myDirection: "PARTICIPANT_TO_LEADER",
        publishedReviews: [
          { id: "received-order-review", direction: "LEADER_TO_PARTICIPANT", authorNickname: "Host",
            rating: 4, content: "Received as participant", createdAt: "2026-10-26T00:00:00Z" },
          { id: "authored-order-review", direction: "PARTICIPANT_TO_LEADER", authorNickname: "Moagong",
            rating: 2, content: "Authored by member", createdAt: "2026-10-27T00:00:00Z" },
        ],
      }),
    };
    if (url.endsWith("/not-confirmed-order/reviews")) return { ok: false, status: 409 };
    throw new Error(`Unexpected API request: ${url}`);
  };
  let stateIndex = 0;
  const { MyPageData: StatefulMyPageData } = load("components/MyPageData.tsx", {
    ...basicUiMocks,
    "@/lib/backend-auth": {
      backendUrl: "http://localhost:8080",
      getMemberSession: async () => ({ authenticated: true, user: { id: "member-id", displayName: "Moagong" } }),
      deleteGroupBuy: async () => ({ ok: true }),
    },
    react: {
      ...React,
      useState: initial => {
        const index = stateIndex++;
        return index === 0 ? [latestData ?? initial, value => { latestData = value; }] : [initial, () => {}];
      },
      useEffect: effect => effects.push(effect),
    },
  }, { fetch });
  StatefulMyPageData();
  effects[0]();
  await new Promise(setImmediate);
  stateIndex = 0;
  const html = renderToStaticMarkup(React.createElement(StatefulMyPageData));
  assert.match(html, /Moagong님/);
  assert.match(html, /모아 신뢰도/);
  assert.match(html, /Received as host/);
  assert.match(html, /Received as participant/);
  assert.doesNotMatch(html, /Authored by member/);
});

test("mypage shows a genuine empty state when no received reviews exist", () => {
  const profile = {
    id: "member-id", nickname: "Moagong", joinedAt: "2026-01-01T00:00:00Z", groupBuyCount: 0, groupBuys: [],
    trustScore: null, trustDataSufficient: false, completedTransactionCount: 0, deliveryEvidenceCount: 0,
    publicReviewCount: 0, averageReviewRating: null, reviews: [],
  };
  let stateIndex = 0;
  const { MyPageData } = load("components/MyPageData.tsx", {
    ...basicUiMocks,
    "@/lib/backend-auth": {
      backendUrl: "http://localhost:8080",
      getMemberSession: async () => ({ authenticated: true, user: { id: "member-id", displayName: "Moagong" } }),
      deleteGroupBuy: async () => ({ ok: true }),
    },
    react: {
      ...React,
      useState: initial => [stateIndex++ === 0 ? {
        session: { authenticated: true, user: { id: "member-id", displayName: "Moagong" } },
        created: [], orders: [], profile, receivedReviews: [], reviewsError: null,
        profileError: null, loading: false, error: null,
      } : initial, () => {}],
      useEffect: () => {},
    },
  });
  const html = renderToStaticMarkup(React.createElement(MyPageData));
  assert.match(html, /아직 공개된 후기가 없습니다/);
  assert.match(html, /받은 공개 후기/);
  assert.match(html, />0<span class="ml-1 text-sm font-medium">건<\/span>/);
});

test("quantity controls retain fixed tracks and disabled limits at long prices", () => {
  for (const quantity of [0, 1, 3]) {
    let index = 0;
    const data = { leaderId: "leader", groupBuy: { id: "group", title: "Group", status: "RECRUITING", recruitmentStartsAt: "2020-01-01", recruitmentEndsAt: "2099-01-01" }, products: [{ id: "p", name: "Very long product ".repeat(20), unitPrice: 9999999999.99, stockQuantity: 3, reservedQuantity: 0 }] };
    const values = [data, null, "", "", 0, false, { p: quantity }];
    const { GroupBuyDetail } = load("components/GroupBuyDetail.tsx", { ...basicUiMocks,
      "@/components/CategorySelector":{CategoryLabel:()=>null},
      "@/components/ExistingOrderCard":{ExistingOrderCard:()=>null},
      react: { ...React, useState: () => [values[index++], () => {}], useEffect: () => {}, useMemo: fn => fn() },
      "next/navigation": { useRouter: () => ({ push: () => {} }) },
      "@/lib/group-buy-api": { formatDate: value => value, statusLabels: { RECRUITING: "모집 중" } },
    });
    const html = renderToStaticMarkup(React.createElement(GroupBuyDetail, { id: "group" }));
    assert.match(html, /grid-cols-\[32px_40px_32px\]/); assert.match(html, /col-span-2 min-w-0 break-all/);
    assert.match(html, /9,999,999,999.99/);
    const minus = html.match(/<button[^>]*aria-label="[^"]*수량 감소"[^>]*>/)[0];
    const plus = html.match(/<button[^>]*aria-label="[^"]*수량 증가"[^>]*>/)[0];
    assert.equal(minus.includes('disabled=""'), quantity === 0); assert.equal(plus.includes('disabled=""'), quantity === 3);
  }
});

test("postcode selection requires five digits and road address before updating checkout", async () => {
  const effects = []; const changes = []; let options;
  const { PostcodeSearch } = load("components/PostcodeSearch.tsx", {
    react: { ...React, useState: value => [typeof value === "boolean" ? true : value, () => {}], useRef: () => ({ current: { focus() {} } }), useEffect: fn => effects.push(fn) },
  }, { window: { kakao: { Postcode: class { constructor(value) { options = value; } embed() {} } } } });
  renderToStaticMarkup(React.createElement(PostcodeSearch, { onSelect: (...values) => changes.push(values) }));
  effects[0](); await new Promise(setImmediate);
  options.oncomplete({ zonecode: "abcde", roadAddress: "Address" }); assert.equal(changes.length, 0);
  options.oncomplete({ zonecode: "00000", roadAddress: "", autoRoadAddress: "" }); assert.equal(changes.length, 0);
  options.oncomplete({ zonecode: "00000", roadAddress: "TEST ADDRESS" }); assert.deepEqual(changes, [["00000", "TEST ADDRESS"]]);
});

test("order detail renders each snapshot thumbnail with separate payment and address sections", () => {
  let index = 0;
  const Thumbnail = load("components/OrderThumbnail.tsx", { ...basicUiMocks, react: { ...React, useState: () => [false, () => {}] } }).OrderThumbnail;
  const { OrderDetails } = load("components/OrderDetails.tsx", { ...basicUiMocks,
    react: { ...React, useState: () => [[orderFixture, ""][index++], () => {}], useEffect: () => {} },
    "@/components/OrderThumbnail": { OrderThumbnail: Thumbnail },
    "@/components/PaymentNotice": { PaymentNotice: () => React.createElement("section", null, "무통장입금 안내") },
    "@/components/CancellationDetails": { CancellationDetails: () => null },
    "@/lib/group-buy-api": { formatDate: value => value },
  });
  const html = renderToStaticMarkup(React.createElement(OrderDetails, { orderId: "order-a", completed: false }));
  assert.match(html, /item.png/); assert.match(html, /Long product name/); assert.match(html, /입금 대기/);
  assert.match(html,/무통장입금 안내/); assert.match(html,/국내 입고/); assert.match(html,/미입금 주문 취소/);
  assert.match(html, /<details[^>]*><summary[^>]*>주문서 상세 · Private group/);
});

test("leader cancellation dialog supports deadline-less orders and hides terminal actions", async () => {
  const calls = []; const updates = []; let closes = 0;
  function component(status, checked = true) {
    let index = 0;
    const states = ["  Leader reason  ", checked, false, ""];
    return load("components/LeaderOrderCancellation.tsx", {
      react: { ...React, useState: () => [states[index++], () => {}], useRef: () => ({ current: { close: () => closes++, showModal() {} } }) },
      "@/lib/backend-auth": { backendMutation: async (path, init) => { calls.push({ path, init }); return { ok: true, json: async () => ({ ...orderFixture, status: "CANCELLED", cancellationReason: "Leader reason" }) }; } },
    }).LeaderOrderCancellation({ order: { ...orderFixture, status, payment: null }, onCancelled: order => updates.push(order) });
  }
  const element = component("PENDING"); const html = renderToStaticMarkup(element);
  assert.match(html, /주문 취소/); assert.match(html, /<dialog/); assert.match(html, /실제 은행 내역/); assert.match(html, /예약 재고가 해제/);
  await findElement(element, "form").props.onSubmit({ preventDefault() {} });
  assert.equal(calls[0].path, "/api/me/orders/order-a/leader-cancel");
  assert.equal(JSON.parse(calls[0].init.body).reason, "Leader reason"); assert.equal(updates[0].status, "CANCELLED"); assert.equal(closes, 1);
  await findElement(component("PENDING", false), "form").props.onSubmit({ preventDefault() {} }); assert.equal(calls.length, 1);
  assert.equal(component("CONFIRMED"), null); assert.equal(component("CANCELLED"), null);
});

test("cancellation reason and time are shown without removing legacy cancellation history", () => {
  const { CancellationDetails } = load("components/CancellationDetails.tsx", { "@/lib/group-buy-api": { formatDate: value => value } });
  const html = renderToStaticMarkup(React.createElement(CancellationDetails, { order: { ...orderFixture, status: "CANCELLED", cancellationReason: "Leader reason", cancelledAt: "2026-10-23T00:00:00Z" } }));
  assert.match(html, /Leader reason/); assert.match(html, /2026-10-23/); assert.match(html, /자동 환불되지/);
  const legacy = renderToStaticMarkup(React.createElement(CancellationDetails, { order: { ...orderFixture, status: "CANCELLED", cancellationReason: null, cancelledAt: null } }));
  assert.match(legacy, /사유 기록 없음/); assert.match(legacy, /기존 기록 없음/);
});

function editFormHarness(restricted = true) {
  let index = 0; let update;
  const detail = { leaderId: "leader", groupBuy: { id: "group", title: "Group", description: "Description", type: "ORDER", status: "RECRUITING", recruitmentStartsAt: "2020-01-01T00:00:12.345Z", recruitmentEndsAt: "2020-02-01T00:00:34.567Z" }, products: [{ id: "p", name: "Product", unitPrice: 10, stockQuantity: 5, reservedQuantity: 2, imageUrl: null }] };
  const states = [
    detail, "Group", "Description", "DOMESTIC", "", "2020-01-01T09:00", "2020-02-01T09:00",
    null, null,
    [{ id: "p", name: "Product", description: "", price: "10", quantity: "8", slotCode: "", image: null, originalImage: null }],
    false, false, "", { inventoryOnly: restricted, canExtendRecruitment: true }, "",
  ];
  const { GroupBuyEditForm } = load("components/GroupBuyEditForm.tsx", {
    "@/components/CategorySelector":{CategorySelector:()=>null},
    ...basicUiMocks,
    react: { ...React, useState: initial => index < states.length ? [states[index++], () => {}] : [initial, () => {}], useEffect: () => {}, useRef: value => ({ current: value }) },
    "next/navigation": { useRouter: () => ({ replace() {}, refresh() {} }) },
    "@/lib/backend-auth": { updateGroupBuy: async (id, body) => { update = { id, body }; return { ok: true }; } },
    "@/lib/group-buy-preview": {},
  });
  return { element: GroupBuyEditForm({ id: "group" }), update: () => update };
}
function findElements(element, tag) {
  if (!element || typeof element !== "object") return [];
  return [ ...(element.type === tag ? [element] : []), ...React.Children.toArray(element.props?.children).flatMap(child => findElements(child, tag)) ];
}
test("ordered group edit locks metadata and start but permits stock increase and ending extension", async () => {
  const { element, update } = editFormHarness();
  const inputs = findElements(element, "input");
  assert.equal(inputs.find(input => input.props.value === "Group").props.disabled, true);
  assert.equal(inputs.find(input => input.props.value === "2020-01-01T09:00").props.disabled, true);
  assert.equal(inputs.find(input => input.props.value === "2020-02-01T09:00").props.disabled, false);
  assert.equal(inputs.find(input => input.props.value === "Product").props.disabled, true);
  assert.equal(inputs.find(input => input.props.value === "10").props.disabled, true);
  assert.equal(inputs.find(input => input.props.value === "8").props.min, 5);
  const buttons = findElements(element, "button");
  assert.equal(buttons.find(button => React.Children.toArray(button.props.children).includes(" 상품 추가")).props.disabled, true);
  const save = buttons.find(button => button.props.children === "변경 내용 저장");
  save.props.onClick(); await new Promise(setImmediate);
  assert.equal(update().body.recruitmentStartsAt, "2020-01-01T00:00:12.345Z");
  assert.equal(update().body.recruitmentEndsAt, "2020-02-01T00:00:34.567Z");
  assert.equal(update().body.products[0].stockQuantity, 8); assert.equal(update().body.products[0].unitPrice, "10");
});

test("P0 existing pending and cancelled orders expose their exact detail link and preserved items", () => {
  const { ExistingOrderCard } = load("components/ExistingOrderCard.tsx", {
    ...basicUiMocks,
    "@/components/OrderThumbnail": { OrderThumbnail: ({ name }) => React.createElement("span", null, name) },
    "@/components/PaymentNotice": { PaymentNotice: () => React.createElement("p", null, "무통장입금 안내") },
    "@/components/OrderStatusBadge": { OrderStatusBadge: ({ status }) => React.createElement("span", null, status) },
    "@/lib/group-buy-api": { formatDate: value => value },
  });
  for (const status of ["PENDING", "CONFIRMED", "CANCELLED"]) {
    const html = renderToStaticMarkup(React.createElement(ExistingOrderCard, { order: { ...orderFixture, status } }));
    assert.match(html, /\/mypage\/orders\/order-a/); assert.match(html, /Long product name/); assert.match(html, /9,999,999,999.99/);
    assert.match(html, /내 주문 상세 보기/);
    if (status === "CANCELLED") assert.match(html, /새 주문번호|재주문 가능 여부/);
    if (status === "PENDING") assert.match(html, /무통장입금 안내/);
  }
});

test("P0 checkout checks owned order before selection validation and skips the new order form", async () => {
  const effects=[];const changes=[];const requests=[];
  const group={leaderId:"leader-a",groupBuy:{title:"Group",status:"RECRUITING",recruitmentStartsAt:"2020-01-01",recruitmentEndsAt:"2099-01-01"},products:[]};
  let index=0;
  const {OrderCheckout}=load("components/OrderCheckout.tsx",{
    ...basicUiMocks,
    react:{...React,useState:value=>{const slot=index++;return[value,update=>changes[slot]=update];},useEffect:fn=>effects.push(fn),useMemo:fn=>fn(),useCallback:fn=>fn,useRef:value=>({current:value})},
    "next/navigation":{useRouter:()=>({push(){}})},
    "@/lib/backend-auth":{backendUrl:"http://localhost:8080",getMemberSession:async()=>({authenticated:true,user:{id:"member"}})},
  },{fetch:async url=>{requests.push(url);return{ok:true,status:200,json:async()=>url.endsWith("/my-order")?orderFixture:group};}});
  OrderCheckout({groupBuyId:"group-a",selection:""});effects[0]();await new Promise(setImmediate);
  assert.equal(changes[8].id,"order-a");assert.equal(changes[9],true);assert.equal(changes[2],"");
  assert.equal(requests.some(url=>url.endsWith("/my-order")),true);assert.equal(requests.some(url=>url.endsWith("/order-policy")),false);
  index=0;
  const states=[group,{authenticated:true,user:{id:"member"}},"","",0,false,false,null,orderFixture,true,{recipientName:"",recipientPhone:"",postalCode:"",addressLine1:"",addressLine2:""}];
  const Checkout=load("components/OrderCheckout.tsx",{...basicUiMocks,react:{...React,useState:initial=>[index<states.length?states[index++]:initial,()=>{}],useEffect:()=>{},useMemo:fn=>fn(),useCallback:fn=>fn,useRef:value=>({current:value})},"next/navigation":{useRouter:()=>({push(){}})}}).OrderCheckout;
  const html=renderToStaticMarkup(React.createElement(Checkout,{groupBuyId:"group-a",selection:""}));
  assert.match(html,/내 주문 상세 보기/);assert.doesNotMatch(html,/<form/);assert.match(html,/Long product name/);
});

test("P0 mypage preserves successful orders when hosted group request fails", async () => {
  const effects=[];let index=0;let latest;
  const {MyPageData}=load("components/MyPageData.tsx",{...basicUiMocks,react:{...React,useState:initial=>{const slot=index++;return[initial,value=>{if(slot===0)latest=value;}];},useEffect:fn=>effects.push(fn)},"@/lib/backend-auth":{backendUrl:"http://localhost:8080",getMemberSession:async()=>({authenticated:true,user:{id:"member"}})}},{fetch:async url=>({ok:url.endsWith("/api/me/orders"),json:async()=>[orderFixture]})});
  MyPageData();effects[0]();await new Promise(setImmediate);
  assert.equal(latest.orders[0].id,"order-a");assert.equal(latest.ordersError,null);assert.match(latest.createdError,/불러오지/);assert.equal(latest.error,null);
});

test("host order filters show every status with host-scoped detail and preserved cancellation",()=>{
  const fixtures=[{...orderFixture,id:"confirmed-b",status:"CONFIRMED"},orderFixture,{...orderFixture,id:"cancelled-c",status:"CANCELLED",cancellationReason:"Reason",cancelledAt:"2026-10-23T00:00:00Z"}];
  for(const status of ["","PENDING","CONFIRMED","CANCELLED"]){let index=0;const states=[fixtures,status,false,"",0,false];
    const {HostOrderManagement}=load("components/HostOrderManagement.tsx",{...basicUiMocks,react:{...React,useState:initial=>[index<states.length?states[index++]:initial,()=>{}],useEffect:()=>{}},"@/components/OrderThumbnail":{OrderThumbnail:()=>null},"@/components/LeaderOrderCancellation":{LeaderOrderCancellation:()=>null},"@/components/HostShipmentManagement":{HostShipmentManagement:()=>null},"@/components/HostInboundAndPayments":{HostInboundAndPayments:()=>null}});
    const html=renderToStaticMarkup(React.createElement(HostOrderManagement,{groupId:"group-a"}));
    const visible=fixtures.filter(order=>!status||order.status===status);
    for(const order of visible)assert.match(html,new RegExp(`/mypage/hosted/group-a/orders/${order.id}`));
    assert.equal((html.match(/>주문 상세</g)||[]).length,visible.length);
    if(!status)assert.ok(html.indexOf("/orders/order-a")<html.indexOf("/orders/confirmed-b"));
    if(!status||status==="CANCELLED")assert.match(html,/Reason/);
    assert.match(html,/입금 계좌 설정/);
  }
});

test("category filter URLs round trip search, parent or child selection and pagination",()=>{
  const {parseCatalogFilters,catalogQuery}=load("lib/catalog-filters.ts");
  const filters={q:"원피스 굿즈",status:"RECRUITING",categoryId:"manga-one-piece",page:2,sort:"popular"};
  assert.deepEqual(JSON.parse(JSON.stringify(parseCatalogFilters(catalogQuery(filters)))),filters);
  const reset=parseCatalogFilters("");assert.equal(reset.categoryId,"");assert.equal(reset.page,0);assert.equal(reset.status,"RECRUITING");assert.equal(reset.sort,"latest");
  const all=parseCatalogFilters("?view=all");assert.equal(all.status,"ALL");assert.equal(new URLSearchParams(catalogQuery(all)).has("status"),false);
  const completed=parseCatalogFilters("?progressStatus=COMPLETED");assert.equal(completed.status,"COMPLETED");
  const completedQuery=new URLSearchParams(catalogQuery(completed));assert.equal(completedQuery.get("progressStatus"),"COMPLETED");assert.equal(completedQuery.has("status"),false);
  assert.equal(parseCatalogFilters("?status=CANCELLED").status,"RECRUITING");
  assert.equal(parseCatalogFilters("?sort=unsupported").sort,"latest");
  const invalid=parseCatalogFilters("?page=-1&status=FAKE&type=SLOT");assert.equal(invalid.page,0);assert.equal(invalid.status,"RECRUITING");assert.equal(catalogQuery(invalid).includes("type="),false);
});

test("category selectors reset children on parent change and retain legacy preview values",()=>{
  const categories=[{id:"manga",name:"만화",parentId:null},{id:"manga-one-piece",name:"원피스",parentId:"manga"},{id:"game",name:"게임",parentId:null}];
  const helpers=load("lib/categories.ts",{"@/lib/backend-auth":{backendUrl:"http://localhost:8080"}});
  assert.equal(helpers.resolveCategoryId("게임",categories),"game");assert.equal(helpers.resolveCategoryId("",categories),"");
  const calls=[];let index=0;
  const {CategorySelector}=load("components/CategorySelector.tsx",{react:{...React,useState:initial=>[index++===0?categories:initial,()=>{}],useEffect:()=>{}},"@/lib/categories":helpers});
  const element=CategorySelector({value:"manga-one-piece",onChange:value=>calls.push(value)});
  const selects=findElements(element,"select");assert.equal(selects[0].props.value,"manga");assert.equal(selects[1].props.value,"manga-one-piece");
  selects[0].props.onChange({target:{value:"game"}});assert.equal(calls[0],"game");
});

test("hosted cards use independent full-width order and account links with real counts",()=>{
  let index=0;const values=[{session:{authenticated:true,user:{displayName:"Host"}},orders:[],created:[{id:"group-a",title:"Group",description:"Description",status:"RECRUITING",recruitmentEndsAt:"2099-01-01T00:00:00Z",productCount:2,orderCount:3,pendingOrderCount:1}],loading:false,error:null},null,""];
  const {MyPageData}=load("components/MyPageData.tsx",{...basicUiMocks,react:{...React,useState:initial=>[index<values.length?values[index++]:initial,()=>{}],useEffect:()=>{}}});
  const html=renderToStaticMarkup(React.createElement(MyPageData,{view:"hosted"}));
  assert.match(html,/\/mypage\/hosted\/group-a\/orders/);assert.match(html,/\/mypage\/hosted\/group-a\/bank/);assert.match(html,/주문 3건/);assert.match(html,/입금 대기 1건/);assert.doesNotMatch(html,/<form/);
});

test("mypage navigation links actual dashboard, orders, hosted and account routes",()=>{
  const {MyPageShell}=load("components/MyPageShell.tsx",{...basicUiMocks,react:{...React,useState:()=>[true,()=>{}]}});
  const html=renderToStaticMarkup(React.createElement(MyPageShell,{title:"Test"}));
  for(const path of ["/mypage","/mypage/orders","/mypage/hosted","/mypage/interests","/mypage/account"])assert.match(html,new RegExp(`href="${path}"`));
  assert.match(html,/role="dialog" aria-modal="true"/);
  assert.match(html,/aria-current="page"/);
  assert.match(html,/aria-expanded="true" aria-controls="mypage-drawer"/);
});

test("mypage drawer supports escape, focus handling and reduced motion",()=>{
  const source=fs.readFileSync("components/MyPageShell.tsx","utf8");
  assert.match(source,/event\.key === "Escape"/);
  assert.match(source,/event\.shiftKey && document\.activeElement === focusable\[0\]/);
  assert.match(source,/closeRef\.current\?\.focus\(\)/);
  assert.match(source,/triggerRef\.current\?\.focus\(\)/);
  assert.match(source,/onClick=\{closeMenu\}/);
  assert.match(source,/motion-reduce:transition-none/);
});

test("reorder button is only rendered after the server permits cancelled-order reentry",()=>{
  for(const allowed of [null,false,true]){let index=0;const {ReorderLink}=load("components/ReorderLink.tsx",{...basicUiMocks,react:{...React,useState:initial=>[index++===0?allowed:initial,()=>{}],useEffect:()=>{}}});
    const html=renderToStaticMarkup(React.createElement(ReorderLink,{groupId:"group-a"}));
    assert.equal(/>다시 주문하기</.test(html),allowed===true);if(allowed===true)assert.match(html,/href="\/group-buys\/group-a#order-products"/);
  }
});

test("checkout retries retain the request key and edited payload creates a new attempt",async()=>{
  const groupId="11111111-1111-4111-8111-111111111111",productId="22222222-2222-4222-8222-222222222222";
  const group={leaderId:"leader",groupBuy:{id:groupId,title:"Group",status:"RECRUITING",recruitmentStartsAt:"2020-01-01",recruitmentEndsAt:"2099-01-01"},products:[{id:productId,name:"Product",unitPrice:10,stockQuantity:5,reservedQuantity:0}]};
  let index=0;let count=0;const calls=[];
  const states=[group,{authenticated:true,user:{id:"participant"}},"","",0,true,false,{acceptingOrders:true,paymentHours:24},null,true];
  const {OrderCheckout}=load("components/OrderCheckout.tsx",{...basicUiMocks,react:{...React,useState:initial=>[index<states.length?states[index++]:initial,()=>{}],useEffect:()=>{},useMemo:fn=>fn(),useCallback:fn=>fn,useRef:value=>({current:value})},"next/navigation":{useRouter:()=>({push(){}})},"@/lib/group-buy-api":{formatDate:value=>value,createGroupBuyOrder:async(...args)=>{calls.push(args);return{ok:false,status:500};}}},{crypto:{randomUUID:()=>`test-key-${++count}`}});
  const element=OrderCheckout({groupBuyId:groupId,selection:`${productId}:1`});const form=findElement(element,"form");
  await form.props.onSubmit({preventDefault(){}});await form.props.onSubmit({preventDefault(){}});assert.equal(calls[0][2],calls[1][2]);
  await form.props.onSubmit({preventDefault(){}});assert.equal(calls[1][2],calls[2][2]);
});

function refundPanelHtml(status,detail,host=false,receipt=false,transfer=false,note=""){
  let index=0;const states=[detail,"",0,false,"","","","","50",receipt,transfer,note];
  const {RefundPanel}=load("components/RefundPanel.tsx",{...basicUiMocks,react:{...React,useState:initial=>[index<states.length?states[index++]:initial,()=>{}],useEffect:()=>{}}});
  const element=RefundPanel({order:{...orderFixture,status},host});return{html:renderToStaticMarkup(element),element};
}
test("refund accounts are not collected on ordinary orders or when encryption is disabled",()=>{
  const disabled=refundPanelHtml("CONFIRMED",{enabled:false,refund:null,account:null}).html;
  assert.doesNotMatch(disabled,/<form|계좌번호<input/);assert.match(disabled,/계좌 수집을 중단/);
  const pending=refundPanelHtml("PENDING",{enabled:true,refund:null,account:null}).html;assert.doesNotMatch(pending,/<form/);assert.match(pending,/입금 확인 전/);
  const confirmed=refundPanelHtml("CONFIRMED",{enabled:true,refund:null,account:null}).html;assert.match(confirmed,/환불 계좌번호/);assert.match(confirmed,/환불 사유/);
});

test("refund completion UI requires review, actual transfer acknowledgement and a reason",()=>{
  const refund={status:"REVIEWING",requestedAmount:50,verifiedReceivedAmount:50,requestedAt:"2026-10-23T00:00:00Z",reason:"Test",latePayment:false};
  const blocked=refundPanelHtml("CONFIRMED",{enabled:true,refund,account:null},true);
  const button=findElements(blocked.element,"button").find(button=>button.props.children==="실제 이체 후 환불 완료 기록");assert.equal(button.props.disabled,true);
  const allowed=refundPanelHtml("CONFIRMED",{enabled:true,refund,account:null},true,true,true,"Manual test transfer");
  assert.equal(findElements(allowed.element,"button").find(button=>button.props.children==="실제 이체 후 환불 완료 기록").props.disabled,false);
  assert.match(allowed.html,/은행 시스템의 자동 검증이 아닙니다/);
});

test("order timeline distinguishes payment wait, preparation, shipping and delivery without confusing cancelled orders",()=>{
  const {OrderProgress}=load("components/OrderProgress.tsx");
  const pending=renderToStaticMarkup(React.createElement(OrderProgress,{order:{...orderFixture,status:"PENDING",shipmentStatus:null}}));assert.match(pending,/입금 대기/);assert.match(pending,/입금이 확인되면 배송 준비/);
  const unstarted=renderToStaticMarkup(React.createElement(OrderProgress,{order:{...orderFixture,status:"CONFIRMED",shipmentStatus:null},shipment:null}));assert.match(unstarted,/배송 준비 전/);
  const preparing=renderToStaticMarkup(React.createElement(OrderProgress,{order:{...orderFixture,status:"CONFIRMED"},shipment:{status:"PREPARING",preparingAt:"2026-10-23T00:00:00Z"}}));assert.match(preparing,/배송 준비 중/);
  const shipped=renderToStaticMarkup(React.createElement(OrderProgress,{order:{...orderFixture,status:"CONFIRMED"},shipment:{status:"SHIPPED",carrier:"CJ대한통운",trackingNumber:"123",shippedAt:"2026-10-23T00:00:00Z"}}));assert.match(shipped,/CJ대한통운/);assert.match(shipped,/123/);assert.match(shipped,/발송 일시/);
  const delivered=renderToStaticMarkup(React.createElement(OrderProgress,{order:{...orderFixture,status:"CONFIRMED"},shipment:{status:"DELIVERED",deliveredAt:"2026-10-23T00:00:00Z"}}));assert.match(delivered,/배송 완료/);assert.match(delivered,/배송 완료 일시/);
  const cancelled=renderToStaticMarkup(React.createElement(OrderProgress,{order:{...orderFixture,status:"CANCELLED"},shipment:{status:"DELIVERED"}}));assert.match(cancelled,/취소된 주문/);assert.doesNotMatch(cancelled,/배송 완료 일시/);
});

const shipmentFixture = {
  orderId: "order-a", groupBuyId: "group-a", groupBuyTitle: "Private group", orderStatus: "CONFIRMED",
  participantNickname: "Participant", status: null, carrier: null, trackingNumber: null,
  preparingAt: null, shippedAt: null, deliveredAt: null, updatedAt: null,
  items: [{ productId: "p", name: "Item", quantity: 2 }], canPrepare: true, canShip: false,
  canEditTracking: false, canDeliver: false, blockedReason: null,
};

function shipmentUi(initialShipments=[shipmentFixture], initialFilter="") {
  let hookIndex=0;const state=[initialShipments,initialFilter,{}, "", false, "", "", 0];
  const calls=[];
  const mocks={
    ...basicUiMocks,
    "@/lib/backend-auth": { backendUrl:"http://localhost:8080",backendMutation:async(path,init)=>{calls.push({path,init});return {ok:true,json:async()=>({...shipmentFixture,status:"PREPARING",canPrepare:false,canShip:true})};} },
    react:{...React,useState:initial=>{const slot=hookIndex++;return[state[slot]===undefined?initial:state[slot],value=>{state[slot]=typeof value==="function"?value(state[slot]):value;}];},useEffect:()=>{}},
  };
  const {HostShipmentManagement}=load("components/HostShipmentManagement.tsx",mocks);
  return {render:()=>{hookIndex=0;return HostShipmentManagement({groupId:"group-a"});},calls,state};
}

test("host shipment management renders status filters, eligibility and delivery actions",()=>{
  const delivered={...shipmentFixture,orderId:"delivered",status:"DELIVERED",deliveredAt:"2026-10-23T00:00:00Z",canPrepare:false};
  const shipped={...shipmentFixture,orderId:"shipped",status:"SHIPPED",carrier:"CJ대한통운",trackingNumber:"123",canPrepare:false,canEditTracking:true,canDeliver:true};
  const preparing={...shipmentFixture,orderId:"preparing",status:"PREPARING",canPrepare:false,canShip:true};
  const ui=shipmentUi([shipmentFixture,preparing,shipped,delivered,{...shipmentFixture,orderId:"pending",orderStatus:"PENDING",canPrepare:false,blockedReason:"입금 확인 전에는 배송할 수 없습니다."}]);
  const html=renderToStaticMarkup(ui.render());
  assert.match(html,/배송 관리/);assert.match(html,/배송 준비 등록/);assert.match(html,/발송 처리/);
  assert.match(html,/송장번호 수정/);assert.match(html,/배송 완료 처리/);assert.match(html,/배송 완료/);
  assert.match(html,/입금 확인 전에는 배송할 수 없습니다/);assert.match(html,/택배사 선택/);
  const filter=findElements(ui.render(),"button")[3];
  filter.props.onClick();
  const filtered=renderToStaticMarkup(ui.render());
  assert.match(filtered,/shipped/);assert.doesNotMatch(filtered,/order-a|delivered|pending/);
});

test("host shipment preparation and tracking edits use session mutation routes and normalize tracking input",async()=>{
  const ui=shipmentUi([shipmentFixture]);
  let buttons=findElements(ui.render(),"button");
  await buttons.find(button=>button.props.children==="배송 준비 등록").props.onClick();
  assert.match(ui.calls[0].path,/orders\/order-a\/shipment\/preparing$/);
  assert.equal(ui.calls[0].init.method,undefined);
  const shipped={...shipmentFixture,status:"SHIPPED",carrier:"CJ대한통운",trackingNumber:"123",canPrepare:false,canEditTracking:true,canDeliver:true};
  const editUi=shipmentUi([shipped]);
  const element=editUi.render();
  const inputs=findElements(element,"input");
  inputs[0].props.onChange({target:{value:" 98765 "}});
  const editButtons=findElements(editUi.render(),"button");
  await editButtons.find(button=>button.props.children==="운송장번호 수정").props.onClick();
  assert.equal(editUi.calls[0].init.method,"PATCH");
  assert.deepEqual(JSON.parse(editUi.calls[0].init.body),{carrier:"CJ_LOGISTICS",trackingNumber:"98765"});
});

test("host shipment API conflicts are shown and missing shipment data renders before preparation",async()=>{
  let hookIndex=0;const state=[[shipmentFixture], "", {}, "", false, "", "", 0];
  const {HostShipmentManagement}=load("components/HostShipmentManagement.tsx",{
    ...basicUiMocks,
    "@/lib/backend-auth":{backendUrl:"http://localhost:8080",backendMutation:async()=>({ok:false,status:409,json:async()=>({detail:"환불 검토 중"})})},
    react:{...React,useState:initial=>{const slot=hookIndex++;return[state[slot]===undefined?initial:state[slot],value=>{state[slot]=typeof value==="function"?value(state[slot]):value;}];},useEffect:()=>{}},
  });
  const render=()=>{hookIndex=0;return HostShipmentManagement({groupId:"group-a"});};
  const element=render();
  await findElements(element,"button").find(button=>button.props.children==="배송 준비 등록").props.onClick();
  const html=renderToStaticMarkup(render());
  assert.match(html,/환불 검토 중/);assert.match(html,/배송 준비 전/);
});

test("participant inbound panel renders before receipt information exists",()=>{
  let index=0;
  const data={logistics:{status:"NOT_STARTED",arrivedAt:null,arrivedBy:null},recipient:null,payment:null,orderStatus:"CONFIRMED",refundBlocked:false};
  const {ParticipantSecondPayment}=load("components/ParticipantSecondPayment.tsx",{
    ...basicUiMocks,
    "@/lib/backend-auth":{backendUrl:"http://localhost:8080",backendMutation:async()=>({ok:true})},
    react:{...React,useState:initial=>[index++===0?data:index===3?false:initial,()=>{}],useEffect:()=>{}},
  });
  const html=renderToStaticMarkup(React.createElement(ParticipantSecondPayment,{orderId:"order-a"}));
  assert.match(html,/해외 주문 전/);assert.match(html,/국내 입고가 확인되면/);
  assert.doesNotMatch(html,/<form/);
});

test("participant receipt form links to the official store page for the selected half-delivery method",()=>{
  const data={logistics:{status:"ARRIVED",arrivedAt:"2026-10-23T00:00:00Z",arrivedBy:"leader"},recipient:null,payment:null,refundBlocked:false,orderStatus:"CONFIRMED"};
  function render(deliveryMethod) {
    let index=0;
    const formState={deliveryMethod,recipientName:"TEST RECIPIENT",recipientPhone:"00000000000",postalCode:"",addressLine1:"",addressLine2:"",
      storeName:"CU TEST STORE",storeAddress:"TEST STORE ADDRESS",storeId:""};
    const states=[data,formState,false,false,"","",0];
    const {ParticipantSecondPayment}=load("components/ParticipantSecondPayment.tsx",{
      ...basicUiMocks,
      "@/lib/backend-auth":{backendUrl:"http://localhost:8080",backendMutation:async()=>({ok:true})},
      react:{...React,useState:initial=>[states[index]===undefined?initial:states[index++],()=>{}],useEffect:()=>{},useCallback:fn=>fn},
    });
    return renderToStaticMarkup(React.createElement(ParticipantSecondPayment,{orderId:"order-a"}));
  }
  const cu=render("CU_HALF");
  assert.match(cu,/href="https:\/\/cu\.bgfretail\.com\/store\/list\.do\?category=store"/);
  assert.match(cu,/target="_blank" rel="noopener noreferrer"/);
  assert.match(cu,/min-h-11 w-full/);
  assert.match(cu,/focus-visible:ring-2/);
  assert.match(cu,/CU 알뜰택배 수령이 가능한 지점인지 직접 확인/);
  assert.match(cu,/value="CU TEST STORE"/);
  const gs=render("GS_HALF");
  assert.match(gs,/href="https:\/\/www\.cvsnet\.co\.kr\/main\/index\.do"/);
  assert.match(gs,/GS25 반값택배 수령이 가능한 지점인지 직접 확인/);
  assert.match(gs,/점포 코드 \(선택\)/);
  const home=render("HOME");
  assert.doesNotMatch(home,/CU 공식 매장 검색 열기|GS Postbox 공식 사이트 열기|수령이 가능한 지점인지 직접 확인/);
  assert.match(home,/우편번호 찾기/);
});

test("participant half-delivery receipt submission preserves store fields and optional store ID",async()=>{
  const data={logistics:{status:"ARRIVED",arrivedAt:"2026-10-23T00:00:00Z",arrivedBy:"leader"},recipient:null,payment:null,refundBlocked:false,orderStatus:"CONFIRMED"};
  const formState={deliveryMethod:"CU_HALF",recipientName:" TEST RECIPIENT ",recipientPhone:"00000000000",postalCode:"",addressLine1:"",addressLine2:"",
    storeName:"CU TEST STORE",storeAddress:"TEST STORE ADDRESS",storeId:""};
  let index=0;const states=[data,formState,false,false,"","", "",0];let call;
  const {ParticipantSecondPayment}=load("components/ParticipantSecondPayment.tsx",{
    ...basicUiMocks,
    "@/lib/backend-auth":{backendUrl:"http://localhost:8080",backendMutation:async(path,init)=>{call={path,init};return{ok:true};}},
    react:{...React,useState:initial=>{const slot=index++;return[states[slot]===undefined?initial:states[slot],value=>{states[slot]=typeof value==="function"?value(states[slot]):value;}];},useEffect:()=>{},useCallback:fn=>fn},
  });
  const element=ParticipantSecondPayment({orderId:"order-a"});
  await findElement(element,"form").props.onSubmit({preventDefault(){}});
  assert.equal(call.path,"/api/me/orders/order-a/recipient");
  assert.deepEqual(JSON.parse(call.init.body),{deliveryMethod:"CU_HALF",recipientName:"TEST RECIPIENT",recipientPhone:"00000000000",
    postalCode:null,addressLine1:null,addressLine2:null,storeName:"CU TEST STORE",storeAddress:"TEST STORE ADDRESS",storeId:null});
});

test("host inbound panel shows logistics status, recipient readiness, and second-payment state filters",()=>{
  let index=0;
  const row={orderId:"order-a",batchId:"batch-a",orderStatus:"CONFIRMED",participantNickname:"Participant",totalQuantity:2,
    deliveryMethod:"HOME",recipientName:"TEST RECIPIENT",recipientPhone:"00000000000",postalCode:"00000",addressLine1:"TEST ADDRESS",addressLine2:null,
    storeName:null,storeAddress:null,storeId:null,internationalTotal:1000,participantCount:1,allocationMethod:"EQUAL",
    internationalShare:1000,domesticFee:0,additionalFee:0,totalAmount:1000,status:"PENDING",paymentDeadline:"2026-12-01T00:00:00Z",
    bankName:"TEST BANK",bankAccount:"0000000000",bankHolder:"TEST HOLDER",confirmedAt:null,paymentReportedAt:"2026-10-24T00:00:00Z",
    shippedAt:null,deliveredAt:null,adjustments:[],overdue:true,billingEligible:true,eligible:true,exclusionReason:null};
  const data={logistics:{status:"ARRIVED",arrivedAt:"2026-10-23T00:00:00Z",arrivedBy:"leader"},payments:[row],eligibleParticipants:1,
    internationalTotal:1000,allocationMethod:"EQUAL",currentBatchId:"batch-a"};
  const states=[data,{},"1000","EQUAL","72","", "", false,"","","",0];
  const {HostInboundAndPayments}=load("components/HostInboundAndPayments.tsx",{
    ...basicUiMocks,
    "@/lib/backend-auth":{backendUrl:"http://localhost:8080",backendMutation:async()=>({ok:true,json:async()=>data})},
    react:{...React,useState:initial=>[states[index]===undefined?initial:states[index++],()=>{}],useEffect:()=>{}},
  });
  const html=renderToStaticMarkup(React.createElement(HostInboundAndPayments,{groupId:"group-a"}));
  assert.match(html,/국내 입고 완료/);assert.match(html,/Participant/);assert.match(html,/1,000원/);
  assert.match(html,/기한 초과/);assert.match(html,/정정 사유/);assert.match(html,/입금 확인 현황/);
  assert.ok(html.indexOf("입금 확인 현황")<html.indexOf("2차금 안내 정정"));
  assert.match(fs.readFileSync(path.resolve("components/HostInboundAndPayments.tsx"),"utf8"),/useState<PaymentFilter>\("PENDING"\)/);
});

test("participant receipt form sends the selected destination through the session mutation helper",async()=>{
  const data={logistics:{status:"ARRIVED",arrivedAt:"2026-10-23T00:00:00Z",arrivedBy:"leader"},recipient:null,payment:null,refundBlocked:false,orderStatus:"CONFIRMED"};
  const formState={deliveryMethod:"HOME",recipientName:" TEST RECIPIENT ",recipientPhone:"00000000000",postalCode:"00000",addressLine1:"TEST ADDRESS",
    addressLine2:"TEST UNIT",storeName:"",storeAddress:"",storeId:""};
  let index=0;const states=[data,formState,false,false,"","",0];let call;
  const {ParticipantSecondPayment}=load("components/ParticipantSecondPayment.tsx",{
    ...basicUiMocks,
    "@/lib/backend-auth":{backendUrl:"http://localhost:8080",backendMutation:async(path,init)=>{call={path,init};return{ok:true};}},
    react:{...React,useState:initial=>{const slot=index++;return[states[slot]===undefined?initial:states[slot],value=>{states[slot]=typeof value==="function"?value(states[slot]):value;}];},useEffect:()=>{},useCallback:fn=>fn},
  });
  const element=ParticipantSecondPayment({orderId:"order-a"});
  await findElement(element,"form").props.onSubmit({preventDefault(){}});
  assert.equal(call.path,"/api/me/orders/order-a/recipient");
  assert.deepEqual(JSON.parse(call.init.body),{deliveryMethod:"HOME",recipientName:"TEST RECIPIENT",recipientPhone:"00000000000",
    postalCode:"00000",addressLine1:"TEST ADDRESS",addressLine2:"TEST UNIT",storeName:null,storeAddress:null,storeId:null});
});

test("host settlement publishes reviewed allocation data and reports API errors",async()=>{
  const row={orderId:"order-a",batchId:null,orderStatus:"CONFIRMED",participantNickname:"Participant",totalQuantity:2,
    deliveryMethod:"HOME",recipientName:"TEST RECIPIENT",recipientPhone:"00000000000",postalCode:"00000",addressLine1:"TEST ADDRESS",addressLine2:null,
    storeName:null,storeAddress:null,storeId:null,internationalTotal:0,participantCount:0,allocationMethod:null,
    internationalShare:0,domesticFee:0,additionalFee:0,totalAmount:0,status:null,paymentDeadline:null,bankName:null,bankAccount:null,
    bankHolder:null,confirmedAt:null,paymentReportedAt:null,shippedAt:null,deliveredAt:null,adjustments:[],
    overdue:false,billingEligible:true,eligible:true,exclusionReason:null};
  const excludedRow={...row,orderId:"order-b",participantNickname:"Excluded",billingEligible:false,eligible:false};
  const data={logistics:{status:"ARRIVED",arrivedAt:"2026-10-23T00:00:00Z",arrivedBy:"leader"},payments:[row,excludedRow],
    eligibleParticipants:1,internationalTotal:null,allocationMethod:null,currentBatchId:null};
  const states=[data,{"order-a":{domesticFee:"0",adjustments:[],manualShare:"0"}},"1000","EQUAL","72","", "",false,"","","",0];
  let index=0;let call;let response={ok:true};
  const mocks={
    ...basicUiMocks,
    "@/lib/backend-auth":{backendUrl:"http://localhost:8080",backendMutation:async(path,init)=>{call={path,init};return response;}},
    react:{...React,useState:initial=>{const slot=index++;return[states[slot]===undefined?initial:states[slot],value=>{states[slot]=typeof value==="function"?value(states[slot]):value;}];},useEffect:()=>{},useMemo:fn=>fn()},
  };
  const {HostInboundAndPayments}=load("components/HostInboundAndPayments.tsx",mocks);
  const element=HostInboundAndPayments({groupId:"group-a"});
  await findElements(element,"button").find(button=>button.props.children==="2차금 확정 및 안내").props.onClick();
  await new Promise(setImmediate);
  assert.equal(call.path,"/api/me/group-buys/group-a/second-payments");
  const body=JSON.parse(call.init.body);
  assert.equal(body.internationalTotal,1000);assert.equal(body.allocationMethod,"EQUAL");
  assert.deepEqual(body.orderCosts,[{orderId:"order-a",domesticFee:0,adjustments:[]}]);
  response={ok:false,status:409,json:async()=>({detail:"입고 정산 충돌"})};index=0;
  const failed=HostInboundAndPayments({groupId:"group-a"});
  await findElements(failed,"button").find(button=>button.props.children==="2차금 확정 및 안내").props.onClick();
  await new Promise(setImmediate);
  index=0;
  const errorView=HostInboundAndPayments({groupId:"group-a"});
  assert.match(renderToStaticMarkup(errorView),/입고 정산 충돌/);
});

test("participant reports a second-payment transfer without marking it confirmed",async()=>{
  const payment={status:"PENDING",paymentReportedAt:null,totalAmount:1200,internationalShare:1000,domesticFee:200,
    additionalFee:0,adjustments:[],bankName:"TEST BANK",bankAccount:"0000000000",bankHolder:"TEST HOLDER",
    paymentDeadline:"2026-12-01T00:00:00Z",overdue:false};
  const data={logistics:{status:"ARRIVED",arrivedAt:"2026-10-23T00:00:00Z",arrivedBy:"leader"},
    recipient:{deliveryMethod:"HOME",recipientName:"TEST RECIPIENT",recipientPhone:"00000000000",postalCode:"00000",
      addressLine1:"TEST ADDRESS",addressLine2:null,storeName:null,storeAddress:null,storeId:null},
    payment,refundBlocked:false,orderStatus:"CONFIRMED"};
  let index=0;let call;
  const states=[data,{},false,false,"","", "",0];
  const {ParticipantSecondPayment}=load("components/ParticipantSecondPayment.tsx",{
    ...basicUiMocks,
    "@/lib/backend-auth":{backendUrl:"http://localhost:8080",backendMutation:async(path,init)=>{call={path,init};return{ok:true};}},
    react:{...React,useState:initial=>[states[index]===undefined?initial:states[index++],()=>{}],
      useEffect:()=>{},useCallback:fn=>fn},
    "@/components/PostcodeSearch":{PostcodeSearch:()=>null},
  });
  const element=ParticipantSecondPayment({orderId:"order-a"});
  const html=renderToStaticMarkup(element);
  assert.ok(html.indexOf("입금 금액")<html.indexOf("해외 주문 전"));
  assert.match(html,/TEST BANK · 0000000000 · 예금주 TEST HOLDER/);
  assert.match(html,/입금 기한 · 2026\./);
  const report=findElements(element,"button").find(button=>button.props.children==="입금했어요");
  assert.ok(report);
  await report.props.onClick();
  assert.equal(call.path,"/api/me/orders/order-a/second-payment/report");
  assert.equal(call.init.method,undefined);
  assert.equal(payment.status,"PENDING");
});

test("notification bell shows unread count and opens the selected in-app destination",async()=>{
  const inbox={unreadCount:1,notifications:[{id:"notice-1",title:"2차금 안내",
    content:"입금 기한을 확인해 주세요.",targetPath:"/mypage/orders/order-a",
    createdAt:"2026-10-23T00:00:00Z",readAt:null}]};
  const browser={location:{destinations:[],assign(value){this.destinations.push(value);}}};let mutationPath;
  const hookState=[inbox,"",false];let hookIndex=0;
  const {NotificationBell}=load("components/NotificationBell.tsx",{
    ...basicUiMocks,
    "lucide-react":{Bell:()=>null},
    "@/lib/backend-auth":{backendUrl:"http://localhost:8080",backendMutation:async value=>{mutationPath=value;return{ok:true};}},
    "@/lib/group-buy-api":{formatDate:value=>value},
    react:{...React,useState:initial=>{const slot=hookIndex++;return[hookState[slot]===undefined?initial:hookState[slot],
      value=>{hookState[slot]=typeof value==="function"?value(hookState[slot]):value;}];},
      useEffect:()=>{}},
  },{window:browser});
  const element=NotificationBell();
  const html=renderToStaticMarkup(element);
  assert.match(html,/알림 1개 읽지 않음/);
  assert.match(html,/2차금 안내/);
  const item=findElements(element,"button")[1];
  assert.ok(item);
  await item.props.onClick();
  await new Promise(setImmediate);
  assert.equal(mutationPath,"/api/me/notifications/notice-1/read");
  assert.equal(hookState[1],"");
  assert.equal(browser.location.destinations.length,1);
  assert.equal(browser.location.destinations[0],"/mypage/orders/order-a");
});

test("official carrier links use a verified CJ deep link and safe official fallbacks",()=>{
  const {trackingLink,carriersFor}=load("lib/shipment-tracking.ts");
  const cj=trackingLink("CJ_LOGISTICS","123-456");
  assert.equal(cj.automatic,true);assert.match(cj.url,/^https:\/\/www\.cjlogistics\.com\/ko\/tool\/parcel\/newTracking\?gnbInvcNo=123-456$/);
  const cu=trackingLink("CU_POST","000000");assert.equal(cu.automatic,false);assert.match(cu.url,/^https:\/\/www\.cupost\.co\.kr\//);
  const gs=trackingLink("GS_POSTBOX","000000");assert.equal(gs.automatic,false);assert.match(gs.url,/^https:\/\/www\.cvsnet\.co\.kr\//);
  assert.equal(trackingLink("OTHER","000000"),null);assert.equal(trackingLink("CJ_LOGISTICS","javascript:alert(1)"),null);
  assert.equal(JSON.stringify(carriersFor("CU_HALF")),JSON.stringify(["CU_POST"]));assert.equal(JSON.stringify(carriersFor("GS_HALF")),JSON.stringify(["GS_POSTBOX"]));
});

test("host management routes separate each operational stage and refund starts collapsed",()=>{
  const navigation=fs.readFileSync(path.resolve("components/HostManagementNav.tsx"),"utf8");
  assert.match(navigation,/주문·1차금/);assert.match(navigation,/해외 주문·입고/);assert.match(navigation,/배송지 수집/);assert.match(navigation,/2차금 관리/);assert.match(navigation,/국내 배송/);
  const orderDetails=fs.readFileSync(path.resolve("components/OrderDetails.tsx"),"utf8");
  assert.match(orderDetails,/<details/);assert.match(orderDetails,/<summary[^>]*>취소·환불<\/summary>/);
});

test("host management navigation marks the current route after refresh and links to each section",()=>{
  const sections=["","orders","inbound","recipients","payments","shipments","announcements","inquiries"];
  for(const section of sections){
    const pathname=`/mypage/hosted/group-a${section?`/${section}`:""}`;
    const {HostManagementNav}=load("components/HostManagementNav.tsx",{
      "next/link":{default:({children,...props})=>React.createElement("a",props,children)},
      "next/navigation":{usePathname:()=>pathname},
    });
    const html=renderToStaticMarkup(React.createElement(HostManagementNav,{groupId:"group-a"}));
    assert.match(html,new RegExp(`href="${pathname}" aria-current="page" class="[^"]*bg-black[^"]*text-white`));
  }
});

test("recipient collection links to second-payment management only when every target submitted",()=>{
  const complete={deadline:null,targetCount:2,submittedCount:2,overdueCount:0,excludedCount:0,participants:[]};
  const incomplete={...complete,submittedCount:1};
  function renderRecipients(data){
    let index=0;
    const {HostRecipientManagement}=load("components/HostRecipientManagement.tsx",{
      react:{...React,useState:initial=>[index++===0?data:initial,()=>{}],useEffect:()=>{}},
      "next/link":{default:({children,...props})=>React.createElement("a",props,children)},
      "@/lib/backend-auth":{backendUrl:"http://localhost:8080"},
      "@/lib/group-buy-api":{formatDate:value=>value},
    });
    return renderToStaticMarkup(React.createElement(HostRecipientManagement,{groupId:"group-a"}));
  }
  const completedHtml=renderRecipients(complete);
  assert.match(completedHtml,/대상 참여자의 배송지 제출이 모두 완료되었습니다/);
  assert.match(completedHtml,/href="\/mypage\/hosted\/group-a\/payments"/);
  assert.doesNotMatch(renderRecipients(incomplete),/2차금 관리로 이동/);
});
