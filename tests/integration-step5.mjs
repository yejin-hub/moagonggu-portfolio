import assert from 'node:assert/strict';
import { randomBytes, randomUUID } from 'node:crypto';

// Run only against the isolated STEP 4-3 PostgreSQL instance at localhost:55433.
if (process.env.STEP5_ISOLATED_DB !== 'moagonggu_step43') {
  throw new Error('Set STEP5_ISOLATED_DB=moagonggu_step43 after checking the backend DB URL.');
}

const api = 'http://localhost:8080';
const label = `step5-${randomBytes(5).toString('hex')}`;
class Session {
  cookies = new Map();
  async request(path, method = 'GET', body, csrf = false) {
    const headers = { Origin: 'http://localhost:3000' };
    if (this.cookies.size) headers.Cookie = [...this.cookies].map(([k, v]) => `${k}=${v}`).join('; ');
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (csrf) {
      const response = await this.request('/api/auth/csrf');
      assert.equal(response.status, 200);
      const token = await response.json();
      headers.Cookie = [...this.cookies].map(([k, v]) => `${k}=${v}`).join('; ');
      headers[token.headerName] = token.token;
    }
    const response = await fetch(api + path, {
      method, headers, body: body === undefined ? undefined : JSON.stringify(body), redirect: 'manual',
    });
    for (const value of response.headers.getSetCookie()) {
      const pair = value.split(';', 1)[0];
      const index = pair.indexOf('=');
      if (index > 0) this.cookies.set(pair.slice(0, index), pair.slice(index + 1));
    }
    return response;
  }
}
async function expect(response, status, step) {
  if (response.status !== status) {
    assert.fail(`${step}: HTTP ${response.status}: ${await response.text()}`);
  }
  console.log(`${step}: ${status}`);
  return response.status === 204 || response.status >= 400 ? null : response.json();
}
const host = new Session();
const buyer = new Session();
const guest = new Session();
await expect(await guest.request('/api/health'), 200, 'health');
const page = await fetch('http://localhost:3000/auth/login');
assert.equal(page.status, 200, 'Next login page');
console.log('Next login page: 200');
await expect(await guest.request('/api/me/orders'), 401, 'anonymous order protection');
for (const [session, role] of [[host, 'host'], [buyer, 'buyer']]) {
  const password = randomBytes(24).toString('hex');
  const email = `${label}-${role}@example.test`;
  await expect(await session.request('/api/auth/email/signup', 'POST', {
    email, password, confirmation: password, nickname: role === 'host' ? 'Step5Host' : 'Step5Buyer',
  }, true), 204, `${role} signup`);
  const me = await expect(await session.request('/api/auth/me'), 200, `${role} session`);
  assert.equal(me.authenticated, true);
  if (role === 'buyer') {
    await expect(await session.request('/api/auth/logout', 'POST', undefined, true), 204, 'logout');
    const loggedOut = await expect(await session.request('/api/auth/me'), 200, 'logged-out session');
    assert.equal(loggedOut.authenticated, false);
    await expect(await session.request('/api/auth/email/login', 'POST', { email, password }, true), 204, 'email login');
    assert.equal((await expect(await session.request('/api/auth/me'), 200, 'login session')).authenticated, true);
  }
}

async function createGroup(suffix) {
  const title = `${label} ${suffix}`;
  const group = await expect(await host.request('/api/group-buys', 'POST', {
    title, description: 'STEP 5 isolated API test', type: 'ORDER',
    recruitmentStartsAt: new Date(Date.now() - 60000).toISOString(),
    recruitmentEndsAt: new Date(Date.now() + 7200000).toISOString(),
    products: [{ name: 'Demo item', unitPrice: '1000.00', stockQuantity: 1 }],
  }, true), 201, `${suffix} group create`);
  const id = group.groupBuy.id;
  await expect(await host.request(`/api/me/group-buys/${id}/bank`, 'PUT', {
    bankName: 'Demo Bank', accountNumber: '0000000000', accountHolder: 'Demo Holder', paymentHours: 24,
  }, true), 200, `${suffix} demo bank`);
  const detail = await expect(await guest.request(`/api/group-buys/${id}`), 200, `${suffix} detail`);
  assert.equal(detail.groupBuy.title, title);
  return { id, productId: group.products[0].id };
}
async function apply(group, suffix) {
  const order = await expect(await buyer.request(`/api/group-buys/${group.id}/orders`, 'POST', {
    items: [{ productId: group.productId, quantity: 1 }], requestKey: randomUUID(),
  }, true), 201, `${suffix} reserve`);
  assert.equal(order.status, 'PENDING');
  assert.equal((await expect(await guest.request(`/api/group-buys/${group.id}`), 200, `${suffix} stock`)).products[0].availableQuantity, 0);
  return order.id;
}

const full = await createGroup('full');
const search = await expect(await guest.request(`/api/group-buys?q=${encodeURIComponent(label)}`), 200, 'catalog search');
assert.ok(search.content.some(item => item.id === full.id));
await expect(await buyer.request(`/api/group-buys/${full.id}/orders`, 'POST', {
  items: [{ productId: full.productId, quantity: 1 }], requestKey: randomUUID(),
}), 403, 'order CSRF protection');
const insufficient = await buyer.request(`/api/group-buys/${full.id}/orders`, 'POST', {
  items: [{ productId: full.productId, quantity: 2 }], requestKey: randomUUID(),
}, true);
assert.ok([400, 409].includes(insufficient.status), `insufficient stock: ${insufficient.status}`);
console.log(`insufficient stock blocked: ${insufficient.status}`);
const orderId = await apply(full, 'full');
const duplicate = await buyer.request(`/api/group-buys/${full.id}/orders`, 'POST', {
  items: [{ productId: full.productId, quantity: 1 }], requestKey: randomUUID(),
}, true);
assert.ok([400, 409].includes(duplicate.status), `duplicate order: ${duplicate.status}`);
console.log(`duplicate order blocked: ${duplicate.status}`);
const excess = await host.request(`/api/group-buys/${full.id}/orders`, 'POST', {
  items: [{ productId: full.productId, quantity: 2 }], requestKey: randomUUID(),
}, true);
assert.ok([400, 403, 409].includes(excess.status), `stock/host restriction: ${excess.status}`);
console.log(`stock/host restriction: ${excess.status}`);
await expect(await buyer.request(`/api/me/orders/${orderId}/confirm-payment`, 'POST', undefined, true), 403, 'buyer cannot confirm first payment');
const confirmed = await expect(await host.request(`/api/me/orders/${orderId}/confirm-payment`, 'POST', undefined, true), 200, 'manual first payment confirmation');
assert.equal(confirmed.status, 'CONFIRMED');
await expect(await buyer.request(`/api/me/group-buys/${full.id}/logistics`, 'PATCH', { status: 'EXTERNAL_ORDERED' }, true), 403, 'buyer cannot advance logistics');
for (const status of ['EXTERNAL_ORDERED', 'INTERNATIONAL_SHIPPING', 'ARRIVED']) {
  const result = await expect(await host.request(`/api/me/group-buys/${full.id}/logistics`, 'PATCH', { status }, true), 200, `logistics ${status}`);
  assert.equal(result.status, status);
}
await expect(await buyer.request(`/api/me/orders/${orderId}/recipient`, 'PUT', {
  deliveryMethod: 'HOME', recipientName: 'TEST RECIPIENT', recipientPhone: '00000000000',
  postalCode: '00000', addressLine1: 'TEST ADDRESS', addressLine2: 'TEST UNIT',
}, true), 200, 'recipient submission');
await expect(await buyer.request(`/api/me/group-buys/${full.id}/second-payments`, 'POST', {
  internationalTotal: 100, allocationMethod: 'EQUAL', orderCosts: [{ orderId, domesticFee: 200, adjustments: [] }], paymentHours: 24,
}, true), 403, 'buyer cannot publish second payment');
const batch = await expect(await host.request(`/api/me/group-buys/${full.id}/second-payments`, 'POST', {
  internationalTotal: 100, allocationMethod: 'EQUAL', orderCosts: [{ orderId, domesticFee: 200, adjustments: [] }], paymentHours: 24,
}, true), 200, 'publish second payment');
assert.equal(batch.payments.length, 1);
const second = await expect(await buyer.request(`/api/me/orders/${orderId}/second-payment`, 'GET'), 200, 'buyer second payment');
assert.equal(second.payment.status, 'PENDING');
await expect(await buyer.request(`/api/me/orders/${orderId}/second-payment/report`, 'POST', undefined, true), 200, 'buyer payment report');
await expect(await buyer.request(`/api/me/orders/${orderId}/second-payment/confirm-payment`, 'POST', undefined, true), 403, 'buyer cannot confirm second payment');
const paid = await expect(await host.request(`/api/me/orders/${orderId}/second-payment/confirm-payment`, 'POST', undefined, true), 200, 'manual second payment confirmation');
assert.equal(paid.status, 'CONFIRMED');
await expect(await buyer.request(`/api/me/orders/${orderId}/shipment/preparing`, 'POST', undefined, true), 403, 'buyer cannot prepare shipment');
await expect(await host.request(`/api/me/orders/${orderId}/shipment/preparing`, 'POST', undefined, true), 200, 'prepare shipment');
const shipped = await expect(await host.request(`/api/me/orders/${orderId}/shipment`, 'PATCH', {
  carrier: 'CJ_LOGISTICS', trackingNumber: `TEST-${randomBytes(5).toString('hex')}`,
}, true), 200, 'ship with test tracking');
assert.equal(shipped.status, 'SHIPPED');
await expect(await buyer.request(`/api/me/orders/${orderId}/shipment/status`, 'PATCH', { status: 'DELIVERED' }, true), 403, 'buyer cannot deliver');
const delivered = await expect(await host.request(`/api/me/orders/${orderId}/shipment/status`, 'PATCH', { status: 'DELIVERED' }, true), 200, 'mark delivered');
assert.equal(delivered.status, 'DELIVERED');
await expect(await host.request(`/api/me/orders/${orderId}/shipment/receipt-confirmation`, 'POST', undefined, true), 404, 'host cannot confirm receipt');
const received = await expect(await buyer.request(`/api/me/orders/${orderId}/shipment/receipt-confirmation`, 'POST', undefined, true), 200, 'buyer receipt confirmation');
assert.ok(received.receiptConfirmedAt);
await expect(await guest.request(`/api/me/orders/${orderId}/reviews`), 401, 'anonymous review protection');
await expect(await buyer.request(`/api/me/orders/${orderId}/reviews`, 'POST', { rating: 5, content: 'STEP 5 isolated test' }, true), 200, 'buyer review');
await expect(await host.request(`/api/me/orders/${orderId}/reviews`, 'POST', { rating: 5, content: 'STEP 5 isolated test' }, true), 200, 'host review');
await expect(await buyer.request(`/api/me/orders/${orderId}/reviews`), 200, 'review status');
const owned = await expect(await buyer.request(`/api/me/orders/${orderId}`), 200, 'completed order');
assert.equal(owned.status, 'COMPLETED');
const mine = await expect(await buyer.request('/api/me/orders'), 200, 'buyer mypage orders');
assert.ok(mine.some(item => item.id === orderId));
const hosted = await expect(await host.request('/api/me/group-buys/created'), 200, 'host mypage groups');
assert.ok(hosted.some(item => item.id === full.id));
const notifications = await expect(await buyer.request('/api/me/notifications'), 200, 'buyer notifications');
assert.ok(notifications.notifications?.length > 0);
await expect(await buyer.request('/api/me/notifications/read-all', 'PATCH', undefined, true), 200, 'mark notifications read');
for (const provider of ['kakao', 'naver']) {
  await expect(await guest.request(`/oauth2/authorization/${provider}`), 503, `${provider} OAuth without credentials`);
}

const cancelledGroup = await createGroup('cancel');
const cancelledOrder = await apply(cancelledGroup, 'cancel');
const cancelled = await expect(await buyer.request(`/api/me/orders/${cancelledOrder}/cancel`, 'POST', undefined, true), 200, 'buyer cancellation');
assert.equal(cancelled.status, 'CANCELLED');
assert.equal((await expect(await guest.request(`/api/group-buys/${cancelledGroup.id}`), 200, 'cancelled stock release')).products[0].availableQuantity, 1);
const expiryGroup = await createGroup('expiry');
const expiryOrder = await apply(expiryGroup, 'expiry');
console.log(`RESULT label=${label} fullGroup=${full.id} fullOrder=${orderId} cancelledOrder=${cancelledOrder} expiryOrder=${expiryOrder}`);
