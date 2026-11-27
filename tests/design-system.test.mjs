import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import test from "node:test";

const root = process.cwd();
const read = (file) => fs.readFileSync(path.join(root, file), "utf8");

test("design tokens use the monochrome palette and visible focus treatment", () => {
  const css = read("app/globals.css");
  assert.match(css, /--primary:\s*0 0% 9%/);
  assert.match(css, /--primary-foreground:\s*0 0% 100%/);
  assert.match(css, /--secondary:\s*0 0% 96\.1%/);
  assert.match(css, /--border:\s*220 13% 91%/);
  assert.match(css, /--muted-foreground:\s*220 9% 46%/);
  assert.match(css, /--brand-strong:\s*0 0% 9%/);
  assert.match(css, /--background:\s*0 0% 100%/);
  assert.match(css, /--success:/);
  assert.match(css, /--warning:/);
  assert.match(css, /:focus-visible\s*\{[^}]*#525252/s);
  assert.match(css, /prefers-reduced-motion/);
});

test("core controls share accessible sizing and state styling", () => {
  const button = read("components/ui/button.tsx");
  const input = read("components/ui/input.tsx");
  const badge = read("components/ui/badge.tsx");
  assert.match(button, /min-h-11/);
  assert.match(button, /focus-visible:ring-2/);
  assert.match(input, /h-11/);
  assert.match(input, /disabled:bg-muted/);
  assert.match(badge, /success:/);
  assert.match(badge, /warning:/);
});

test("stage-one shared UI inventory is present", () => {
  const files = [
    "button", "input", "select", "textarea", "badge", "card", "dialog",
    "toast", "empty-state", "skeleton", "pagination", "breadcrumb",
    "stepper", "tabs", "profile-summary", "review-card", "trust-gauge",
    "notification-item",
  ];
  for (const component of files) {
    assert.equal(fs.existsSync(path.join(root, `components/ui/${component}.tsx`)), true, component);
  }
});

test("status and navigation primitives expose non-color semantics", () => {
  assert.match(read("components/ui/stepper.tsx"), /aria-current/);
  assert.match(read("components/ui/tabs.tsx"), /role="tablist"/);
  assert.match(read("components/ui/pagination.tsx"), /aria-current/);
  assert.match(read("components/ui/trust-gauge.tsx"), /aria-valuetext/);
  assert.match(read("components/ui/toast.tsx"), /role=\{tone === "error" \? "alert" : "status"\}/);
});
