import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";

const read = path => fs.readFileSync(new URL(`../${path}`, import.meta.url), "utf8");

test("search autocomplete is debounced and keyboard accessible", () => {
  const source = read("components/SearchDiscovery.tsx");
  assert.match(source, /setTimeout\([^]*250/);
  assert.match(source, /ArrowDown/); assert.match(source, /ArrowUp/);
  assert.match(source, /event\.key === "Enter"/); assert.match(source, /event\.key === "Escape"/);
  assert.match(source, /role="combobox"/); assert.match(source, /role="listbox"/);
});

test("popular and typo suggestions use real search APIs without fallback keywords", () => {
  const source = read("components/SearchDiscovery.tsx");
  assert.match(source, /search\/popular/); assert.match(source, /search\/similar/);
  assert.match(source, /popular\.length > 0/); assert.doesNotMatch(source, /mock|fake|샘플 검색어/i);
});

test("catalog keeps category and recruiting filters while extending the existing search form", () => {
  const source = read("components/GroupBuyCatalog.tsx");
  assert.match(source, /SearchDiscovery/); assert.match(source, /CategorySelector/);
  assert.match(source, /useState\("RECRUITING"\)/); assert.match(source, /value="ALL"/);
});
