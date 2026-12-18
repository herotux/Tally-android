# Family module: existing ledger mapping and sync contract

Status: implementation design for the next milestone. This document does not migrate or upload the user's local notebook.

## What the current app actually stores

The current notebook is S in app/src/main/assets/js/state.js, persisted under the localStorage key tally:v1. Its current data version is 12. Do not change that key, version, migration path, backup format, or existing record IDs as part of Family enablement.

| Current collection | Existing meaning | Family treatment |
|---|---|---|
| accounts[] | Local accounts, opening balances, currency, archive state and optional bank identifiers | Share only when the owner explicitly selects the account. Do not upload full card/IBAN/account numbers by default; sync masked identifiers and bank metadata only unless the user explicitly opts in. |
| txns[] | Canonical money movements: income, expense, transfer, adjustment and loan draw/payment entries | Sync as the canonical ledger event. Add separate household scope, owner, creator, editor and payer identities in the remote representation. Never infer a user ID from payee. |
| loans[] | Borrow/lend agreement header; balance is derived from linked loan entries | Sync the agreement separately from its draw/payment entries. person is the counterparty's display text, not an authenticated user. |
| commitments[] | Installment/check schedule, independent of the ledger until settled | Sync as an obligation. Preserve groupId, part, parts, kind, direction, due, status, and check metadata. |
| financialGoals[] | Virtual savings goals; not a bank balance or transaction | Sync as a household goal only when explicitly shared. |
| goalMoves[] | Virtual earmarks/releases linked to a goal; no ledger movement | Sync as goal allocation history, never as income/expense. |
| assets[] | Manually tracked assets | Keep private unless explicitly shared in a later capability. |
| cats[], types[] | User category/type definitions | Resolve by stable IDs and include only the definitions needed by shared records; do not overwrite a member's private taxonomy. |

## Financial semantics that must not change

### Transactions and attribution

Current transaction records have a stable local id, ts (milliseconds), ISO calendar date, type, amount, account, and type-specific links/fields. Loan entries point to loan; transfers point to to; add-ons use paired feeId / feeOf links.

The remote model must keep these identities distinct:

- owner_user_id: whose financial record/obligation it is.
- created_by_user_id: who entered it.
- updated_by_user_id: who last edited it.
- paid_by_user_id: who actually made/recorded the payment.
- household_id: the household scope, nullable for private records.
- client_record_id: the stable local Tally ID, unique within the household and record type.

A Samira-paid installment belonging to Hamid remains owned by Hamid, has Samira as payer, and creates exactly one canonical expense transaction. The commitment's txn_id points to that transaction. Reports count the transaction once; they do not add the commitment amount a second time.

The existing payee field is free text meaning who was paid or who paid. It is not a trusted payer identity and must not be repurposed as paid_by_user_id.

### Loans

A loan's balance is derived by loanInfo() from its draw and payment entries in txns[]. Do not create a second independently editable paid total as the source of truth. Sync the loan header and all linked entries with their IDs and links intact. A payment must remain one transaction linked to one loan.

### Installments and checks

commitmentSave() creates open obligations. commitmentConfirm() creates one income/expense transaction and stores its ID in txnId, while setting status = done and settledDate. Returned checks change status/history but do not create a cash transaction. Preserve this distinction in database constraints and reports.

A repeated network retry must not create another settlement. Use a unique idempotency key and a unique nullable txn_id link for each settled obligation. The server settlement operation should atomically create/link the transaction and mark the obligation settled.

### Goals

Goals and their moves are virtual planning envelopes. Adding or releasing money in goalMoves[] does not transfer money between bank accounts and does not create an income/expense transaction. Reports must not count goal moves as cash flow.

## Shared vs private scope

- Existing records remain private after upgrading. No silent bulk sharing.
- New records created inside the Family workspace are household-scoped.
- Existing records enter the household only after an explicit share action.
- A shared account can remain legally owned by one member while both members can use it in the app. This does not initiate a bank transfer.
- Household reports aggregate only records with the same authorized household_id.
- Private notes, assets, goals and accounts must not leak through joins, search, exports, realtime channels or sync payloads.
- Every read/write must verify active membership and module entitlement server-side. UI visibility is not authorization.

## Offline-first synchronization contract

The local notebook remains the source of truth for Core and continues working without a network.

Family sync uses a separate outbox and remote cache; it must not write remote metadata into the current tally:v1 objects until a separately reviewed migration is designed.

Each queued operation needs:
- operation_id: random UUID, unique and stable across retries;
- household_id, record_type, client_record_id;
- operation: insert/update/delete;
- base_revision and payload_revision;
- created_at (UTC timestamp) and actor_user_id;
- a tombstone for deletion, rather than immediate remote hard-delete.

The server stores an idempotency receipt for each operation_id. Replaying an accepted operation returns the original result. Conflicts must be explicit; never silently use last-write-wins for money, settlement links, account balances, or ownership. A conflict UI can be designed after the first sync prototype.

## Currency and dates

- Local currency codes are validated as three uppercase letters. Do not hard-code IRR or assume all records use toman.
- Amounts are JavaScript numbers rounded by the app's currency-aware rnd(). Before creating numeric SQL columns, inspect the currency precision rules and choose a database representation that round-trips every supported currency without float drift (prefer integer minor units plus an explicit currency scale, or a carefully bounded NUMERIC strategy).
- Transaction and due dates are ISO YYYY-MM-DD strings. They are calendar dates, not UTC instants; do not convert them through a timezone.
- ts, createdAt and updatedAt are millisecond timestamps locally; convert to UTC timestamptz at the API boundary.

## Identity milestone included in this branch

backend/arianet/migrations/0001_family_identity.draft.sql defines the first server-side boundary only:

- subscription entitlement records (client read-only);
- one active household per user;
- two active members maximum, protected by a row lock and trigger;
- owner-only invitation creation/revocation;
- single-use, expiring UUID invitation tokens;
- idempotent acceptance by the same user;
- read access for active members after expiry, while new invite/accept actions require an active entitlement;
- no direct client writes to identity tables; mutations go through checked RPCs.

It intentionally creates no financial tables and is marked DRAFT. Do not run it against production before validating it in a disposable Arianet project, reviewing SQL with the panel, and testing RLS with two real test accounts.

## Required tests before financial sync

1. User A without entitlement cannot create a household.
2. Entitled User A creates a household and becomes its only owner.
3. User B accepts a valid invite; both can read membership and family metadata.
4. A third user cannot join; two simultaneous acceptance attempts cannot exceed two members.
5. Expired, revoked, reused and malformed invite tokens are rejected.
6. User C cannot read the household, invitation or entitlement of A/B.
7. User B cannot create/revoke an invitation as a non-owner.
8. Expired subscription blocks new family operations but does not delete or hide previously shared data from its members.
9. Core local ledger, restore and backup work unchanged with Family disabled and with no network.
10. A Samira-paid commitment settlement creates exactly one transaction, links it once, and reports it once.
