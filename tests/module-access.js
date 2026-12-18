"use strict";
const assert = require("node:assert/strict");
const modules = require("../app/src/main/assets/js/modules.js");

const now = Date.parse("2026-12-18T12:00:00.000Z");
const active = (overrides = {}) => ({
  verified: true,
  moduleId: "family",
  status: "active",
  expiresAt: "2027-01-01T00:00:00.000Z",
  capabilities: ["household.members", "household.reports"],
  ...overrides,
});

modules.setEntitlementProvider(null);
assert.equal(modules.access("core", now).enabled, true);
assert.equal(modules.access("family", now).enabled, false);
assert.equal(modules.access("family", now).reason, "no-entitlement-provider");
assert.equal(modules.can("unknown", null, now), false);

modules.setEntitlementProvider({ getEntitlement: () => active() });
assert.equal(modules.can("family", null, now), true);
assert.equal(modules.can("family", "household.members", now), true);
assert.equal(modules.can("family", "household.accounts", now), false);
assert.equal(modules.can("core", "anything", now), true);

modules.setEntitlementProvider({ getEntitlement: () => active({ verified: false }) });
assert.equal(modules.access("family", now).reason, "unverified-entitlement");
modules.setEntitlementProvider({ getEntitlement: () => active({ moduleId: "core" }) });
assert.equal(modules.access("family", now).reason, "unverified-entitlement");
modules.setEntitlementProvider({ getEntitlement: () => active({ status: "cancelled" }) });
assert.equal(modules.access("family", now).reason, "inactive-entitlement");
modules.setEntitlementProvider({ getEntitlement: () => active({ expiresAt: "2026-12-01T00:00:00.000Z" }) });
assert.equal(modules.access("family", now).reason, "expired-entitlement");
modules.setEntitlementProvider({ getEntitlement: () => active({ capabilities: null }) });
assert.equal(modules.access("family", now).reason, "missing-capabilities");
modules.setEntitlementProvider({ getEntitlement: () => { throw new Error("offline"); } });
assert.equal(modules.access("family", now).reason, "provider-error");
assert.throws(() => modules.setEntitlementProvider({}), TypeError);
modules.setEntitlementProvider(null);
console.log("PASS modular entitlement gate");
