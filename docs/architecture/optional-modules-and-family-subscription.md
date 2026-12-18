# Optional modules and subscription architecture

## Current implementation boundary

Tally remains an offline-first, local notebook. The existing ledger is stored in the WebView's `localStorage` under `tally:v1`. The Family module must not change, migrate, or own that ledger. This foundation adds only a module registry and a fail-closed entitlement gate.

The Family module is **not connected to a backend yet** and remains unavailable until a trusted entitlement provider is integrated. Do not enable it by editing local settings or adding a hard-coded flag.

## Module contract

- `core`: always available and free.
- `family`: optional subscription module; disabled without a verified entitlement.
- Module IDs are stable product identifiers. Do not use translated labels as IDs.
- The module registry contains capability identifiers, not financial records.
- UI gating is for presentation only. Every BaaS table, RPC, storage object, and sync operation must independently enforce both entitlement and household membership/role using server-side authorization.

## Family module capabilities

The initial two-member household package reserves these capabilities:

- `household.members`: invite, accept, revoke and list membership.
- `household.accounts`: shared visibility/use of selected accounts.
- `household.transactions`: shared transactions with owner, creator and payer attribution.
- `household.loans`: shared lending/borrowing records and payments.
- `household.commitments`: installments, checks and other obligations.
- `household.goals`: shared goals and contributions.
- `household.reports`: aggregate reports over explicitly shared records.
- `household.sync`: offline outbox, retries, conflict handling and tombstones.

## Entitlement provider contract

A provider implements `getEntitlement(moduleId)` and returns a **server-validated** claim:

```js
{
  verified: true,
  moduleId: "family",
  status: "active", // or "trial"
  expiresAt: "2030-01-01T00:00:00.000Z",
  capabilities: ["household.members", "household.reports"]
}
```

The app must not trust a boolean in localStorage, a remote-config value editable by the client, or an unsigned cached JSON response as proof of purchase. A future adapter may verify a signed entitlement offline and apply a bounded offline grace period. Until signature verification and server-side enforcement exist, the module fails closed.

## Data and subscription lifecycle

- Subscription expiry disables new shared writes and sync; it never deletes local or cloud data.
- Read/export access to previously synced household data must follow a documented grace/read-only policy. Never silently erase a member's data when a subscription expires or is cancelled.
- Personal records remain private by default. A record enters the household only through an explicit sharing action or a household-scoped creation flow.
- Store `owner_user_id`, `created_by`, `updated_by`, and `paid_by_user_id` separately.
- A payment is one canonical ledger event. A loan/installment/check schedule is not itself a payment; settlement links to exactly one transaction to prevent double counting.
- Accounts may be owned by one member while shared for household use. Sharing an account does not transfer legal ownership or move money at the bank.
- The initial household limit is two members, enforced by the backend transactionally, not only by the UI.

## Future BaaS integration

Before creating production migrations, map the current models and semantics in `state.js`, `loans.js`, `commitments.js`, `goals.js`, and backup/restore. Design server-side RLS/policies for every table and storage bucket. Never ship a service-role key in the APK.

The first BaaS milestone should add authentication and a household membership handshake without moving or rewriting the local ledger. Then add an outbox-based sync adapter with stable client IDs, idempotency keys, revisions, conflict resolution, and deletion tombstones. Do not enable network access until the transport, redirect/deep-link flow, privacy disclosure, and security policies have been reviewed.

## Safe disable behavior

Disabling the module or expiring a subscription must:
1. hide/disable Family entry points and reject new family actions;
2. stop family sync after any in-flight operation is safely resolved;
3. preserve all local data and pending export capability;
4. never delete a household or change the personal notebook;
5. show a clear read-only/export state for previously synced data.

## Test expectations

- no provider, malformed claim, wrong module, inactive status, missing capabilities and expiry all deny Family access;
- active/trial verified claims allow only declared capabilities;
- Core remains available in every state;
- changing module access never mutates the Tally ledger or backup format.
