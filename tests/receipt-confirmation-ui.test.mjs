import assert from "node:assert/strict";
import fs from "node:fs";
import test from "node:test";

test("participant order detail confirms receipt and displays the recorded time", () => {
  const detail = fs.readFileSync("components/OrderDetails.tsx", "utf8");
  assert.match(detail, /!hostGroupId && !shipment\?\.receiptConfirmedAt && order\.status === "COMPLETED" && shipment\?\.status === "DELIVERED" && shipment\.deliveredAt/);
  assert.match(detail, /onClick=\{\(\) => void confirmReceipt\(\)\}/);
  assert.match(detail, /shipment\/receipt-confirmation/);
  assert.match(detail, /setShipment\(await response\.json\(\) as ShipmentResponse\)/);
  assert.match(detail, /수령 확인 완료 · \{formatDate\(shipment\.receiptConfirmedAt\)\}/);
});
