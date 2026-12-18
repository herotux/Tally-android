/*
 * modules.js — Optional product modules and their subscription gates.
 *
 * This file deliberately knows nothing about Tally's ledger, localStorage, or a specific BaaS.
 * A provider must supply server-validated entitlement claims. Missing, invalid, expired, or
 * unknown claims fail closed. UI checks here are not a security boundary: the backend must
 * enforce the same entitlement and membership rules on every protected operation.
 */
(function (root, factory) {
  "use strict";
  const api = factory();
  root.TallyModules = api;
  if (typeof module !== "undefined" && module.exports) module.exports = api;
})(typeof window !== "undefined" ? window : globalThis, function () {
  "use strict";

  const DEFINITIONS = Object.freeze({
    core: Object.freeze({ id: "core", tier: "free", defaultEnabled: true }),
    family: Object.freeze({
      id: "family",
      tier: "subscription",
      defaultEnabled: false,
      maxMembers: 2,
      capabilities: Object.freeze([
        "household.members",
        "household.accounts",
        "household.transactions",
        "household.loans",
        "household.commitments",
        "household.goals",
        "household.reports",
        "household.sync",
      ]),
    }),
  });

  let provider = null;

  function setEntitlementProvider(next) {
    if (next !== null && (!next || typeof next.getEntitlement !== "function")) {
      throw new TypeError("Entitlement provider must implement getEntitlement(moduleId)");
    }
    provider = next;
  }

  function definition(moduleId) {
    return Object.prototype.hasOwnProperty.call(DEFINITIONS, moduleId) ? DEFINITIONS[moduleId] : null;
  }

  /*
   * getEntitlement must return a claim already validated by a trusted adapter:
   * { verified: true, moduleId, status: "active"|"trial", expiresAt: ISO timestamp,
   *   capabilities: string[] }. The app never treats a user-editable setting as a license.
   */
  function access(moduleId, now) {
    const def = definition(moduleId);
    if (!def) return { enabled: false, reason: "unknown-module" };
    if (def.tier === "free") return { enabled: true, reason: "free" };
    if (!provider) return { enabled: false, reason: "no-entitlement-provider" };

    let claim;
    try {
      claim = provider.getEntitlement(moduleId);
    } catch (error) {
      return { enabled: false, reason: "provider-error" };
    }
    if (!claim || claim.verified !== true || claim.moduleId !== moduleId) {
      return { enabled: false, reason: "unverified-entitlement" };
    }
    if (claim.status !== "active" && claim.status !== "trial") {
      return { enabled: false, reason: "inactive-entitlement" };
    }
    const expiresAt = Date.parse(claim.expiresAt);
    if (!Number.isFinite(expiresAt) || expiresAt <= (Number.isFinite(now) ? now : Date.now())) {
      return { enabled: false, reason: "expired-entitlement" };
    }
    if (!Array.isArray(claim.capabilities)) {
      return { enabled: false, reason: "missing-capabilities" };
    }
    return { enabled: true, reason: claim.status, capabilities: claim.capabilities.slice() };
  }

  function can(moduleId, capability, now) {
    const result = access(moduleId, now);
    if (!result.enabled) return false;
    if (!capability) return true;
    return moduleId === "core" || result.capabilities.includes(capability);
  }

  return Object.freeze({ definitions: DEFINITIONS, definition, setEntitlementProvider, access, can });
});
