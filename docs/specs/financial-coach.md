# Financial coach: technical design

Status: approved product direction
Target: Tally 1.8.0, after 1.7.0 spending limits
Data format: v11 (after limits' v10)
Product decisions: goal methods = percentage + fixed amount; analysis window = six months; coach mode = adaptive and proactive.

## 1. Product promise

The coach helps a person make a realistic plan for a chosen financial goal by explaining their own spending history and proposing changes they can accept, edit or reject. It is not an investment adviser, bank connection, automatic categorizer or money-moving agent.

The first use case is a savings goal such as setting aside money toward buying gold. The same goal model must also support an emergency fund, a purchase, debt repayment or another user-defined goal. A gold goal means saving a stated amount toward that goal; it must never be presented as a recommendation that gold will rise or that now is a good time to buy.

## 2. Decisions and defaults

- Goal amount: support both a percentage of income and a fixed monthly amount. The user may set either or both. When both are set on the same goal, the monthly target is the greater of the two, not their sum; show the calculation in plain language to prevent double counting. The user can change this rule only by choosing a different target explicitly.
- Income base: use money-in entries actually recorded in the goal's currency during the relevant budget period. Planned but not received income is not treated as available money.
- Analysis window: the six most recent completed calendar months, plus the current month-to-date shown separately. If fewer than three usable completed months exist, the coach must say the evidence is limited and avoid confident reduction recommendations.
- Behaviour: proactive. After a month closes, or when the person opens the coach after meaningful new activity, refresh the analysis and show at most a small number of actionable suggestions. Never interrupt entry recording with a coach prompt.
- Every suggestion is optional. Accepting a suggestion creates or updates a proposed limit/goal plan only after a clear confirmation. Rejection and edits are remembered to avoid repeating the same unsuitable advice.

## 3. Scope

### First release

1. A goal editor for name, purpose, currency, target date (optional), percentage of income, fixed monthly amount, and priority.
2. A six-month spending and income analysis using Tally's existing transaction semantics.
3. Category-level proposed limits and a feasible monthly plan.
4. A scenario view: current pattern, cautious reductions, and the effect on the goal date or monthly contribution.
5. Adaptive feedback: accepted, edited, dismissed, and later-achieved recommendations are recorded.
6. A calm monthly review in Plan; no new top-level tab is required.
7. A clear explanation and a user-editable classification for essential, optimizable, optional, and unknown expenses.

### Explicitly out of scope

- Buying or selling gold, securities or any asset; price forecasts; buy/sell timing; promised returns.
- Live gold, currency, inflation or market feeds. The core coach must work offline and must not gain internet permission.
- Bank synchronization, automatic transaction categorization, automatic transfers, automatic edits to entries or account balances.
- A cloud AI service or sending financial records off-device.
- Carrying unused limits forward in the first release.
- Shame, streaks, red warning screens, nagging alerts or language that calls a person irresponsible.

## 4. Analysis rules

### 4.1 Transaction source of truth

Reuse the same spending and income aggregation rules as Summary and limits. Spending is counted through the existing `eachSpend()` semantics. Include charges and write-offs exactly where Summary counts them. Exclude transfers, loan principal movements and balance fixes. Do not build a second subtly different definition of spending.

Use only saved, non-deleted records and respect the same archive and date rules as the existing Summary. Keep currencies separate; never add amounts from different currencies without an explicit conversion already supported by Tally.

### 4.2 Six-month baseline

For each currency and category, calculate:
- total and monthly average across usable completed months;
- median monthly amount, to reduce the effect of one unusual month;
- month-by-month trend and current-month-to-date separately;
- number of active months and data coverage;
- share of total recorded spending;
- recurring pattern candidates, clearly marked as candidates rather than facts.

A month with no recorded activity is not automatically a zero-spend month if the notebook appears incomplete. The coach must distinguish missing data from a genuine zero where the available records permit it.

### 4.3 Inflation-aware interpretation for Iran

Amounts in toman/rial are nominal. The app must not interpret a higher nominal amount by itself as higher consumption or careless spending. Without a trusted price index and item quantities, it cannot reliably separate inflation from a change in use.

Therefore:
- say “recorded amount increased” rather than “you consumed more”;
- compare category shares, frequency and available entry counts alongside nominal totals;
- avoid suggesting cuts to food, medicine, housing, utilities or transport solely because their nominal totals rose;
- ask the user to confirm whether a change is due to price, quantity, a one-off purchase or a changed routine;
- let the user mark a category or expense as protected/essential;
- never silently inflation-adjust old entries or rewrite history.

The coach can use a user-entered expected income or price-change note as context, but it must label it as user-provided, not verified economic data.

### 4.4 Expense flexibility

Each category can be classified by the user, with suggested defaults that remain editable:
- Essential / protected;
- Essential but optimizable;
- Optional / reducible;
- Unknown — ask before recommending.

Do not automatically classify a category as wasteful. Large, irregular or unusual spending is a reason to ask, not a reason to judge. Health, food, housing, education, caregiving and work-related costs require particular caution.

### 4.5 Confidence

Confidence depends on usable month count, data coverage, category consistency and recurring-pattern evidence:
- Low: fewer than three usable completed months, substantial missing records, or unstable categories;
- Medium: three to five usable months or partial coverage;
- Higher: six usable months with reasonably consistent records.

The UI should explain why confidence is limited. Confidence is not a claim that the recommendation will succeed.

## 5. Goal and budget calculations

For a goal in currency C and budget period P:
- `income(P,C)` is recorded received income in C during P, under the same Summary rules.
- `percentageTarget = income(P,C) × percentage / 100`.
- `fixedTarget` is the user's fixed amount for P.
- If both are enabled, `goalTarget = max(percentageTarget, fixedTarget)`; otherwise use the enabled target.
- `availableForGoal = max(0, income - protected essentials - due commitments - other user-approved allocations)`.
- If the target exceeds the amount plausibly available, show the shortfall and offer lower-target or longer-timeline scenarios. Never force category limits to make the arithmetic look feasible.

The budget proposal must account for:
- repeating and one-off due items in Plan;
- debt and instalment commitments already represented in Tally;
- protected categories;
- income variability and months with no recorded income;
- the person's selected accounts and currency.

Avoid double-counting: a planned item and its posted transaction must not both reduce the same period's available amount. Reuse Plan's own paid/ticked-off and occurrence logic where possible.

A scenario must show the baseline, proposed change per category, total freed amount, goal contribution and remaining buffer. It must not allocate every remaining unit of income; preserve a user-visible buffer for unplanned costs.

## 6. Recommendations and adaptation

Every recommendation contains:
- what was observed, with dates and amounts;
- what is suggested, and why this category is considered flexible;
- a conservative estimated monthly effect or a range, not false precision;
- what remains unchanged/protected;
- confidence and the data window used;
- Accept, Edit, Not now and Not suitable actions.

Adaptive rules:
- Accepted: remember the chosen limit and evaluate it against later actual spending.
- Edited: treat the user's edited value as the preferred constraint.
- Not now: snooze the same suggestion for a reasonable interval.
- Not suitable: record the reason/category so the same advice is not repeated without new evidence.
- Missed target: explain the difference neutrally and offer a revised plan; do not call it failure.
- Goal reached or paused: stop proactive prompts for that goal.

Do not learn from a rejection by silently changing the user's category data. Feedback affects recommendation ranking and presentation only.

## 7. Iran-specific savings goal and gold

A goal may be named “پس‌انداز برای خرید طلا” and expressed in toman/rial. The first release tracks the cash amount saved toward the goal only. It does not claim that this amount buys a fixed weight of gold, because gold prices, FX rates, taxes, premiums and coin/ornament spreads change.

If the user later records an asset purchase in Tally, it remains an ordinary user-entered asset transaction and must not be inferred from the goal. No live price is required for the coach. If a future release adds manually entered gold quantity or price, that must be a separate, explicit asset feature with its own tests and no investment forecast.

## 8. Data model proposal (v11)

Keep this additive and optional so older notebooks migrate safely. Exact field names must be reconciled with the current model during implementation; do not rename existing fields just to match this proposal.

- `coachSettings`: enabled flag, analysis window (initially 6), last analysis date, and per-currency review preferences.
- `financialGoals[]`: stable id, name, currency, target amount, active/paused/completed state, optional target date, optional percentage, optional fixed monthly amount, priority, created/updated dates. Multiple goals are supported at the same time.
- `goalMoves[]`: append-only virtual allocation events with stable id, goal id, direction (`add` or `release`), positive amount, date, timestamp and optional note. Currency is inherited from the referenced goal; it is never inferred from a different account or mixed with another currency.
- The current virtual balance of a goal is the sum of its additions minus releases. Progress is `min(100%, virtual balance / target amount)`; remaining amount is never negative. A completed goal stops new additions but still permits releases and remains included in allocated-cash totals.
- A virtual envelope is an earmark of existing cash, not a bank account or asset. It creates no transaction, transfer, account-balance change or new net worth. Total allocations in a currency are compared with the current balances of active non-card accounts in that currency. If allocations exceed available cash, show the shortfall clearly; never silently rewrite allocations. Available unallocated cash is `max(0, cash balances − all goal allocations)`.
- A goal’s currency is locked after its first allocation event so historical amounts can never be reinterpreted in another currency.
- Deleting a goal with a positive virtual balance is blocked until the user releases its allocation. Deleting an empty goal removes its related allocation history only after confirmation. Pausing a goal preserves its balance and still counts it as allocated cash.
- For one goal, the monthly contribution target is the greater of the fixed amount and the percentage of received income when both are set. Across different goals, the individual targets are added for the global feasibility check; they are not merged or double-counted. The current month-to-date estimate subtracts recorded spending, open Plan payments due this month, loan amounts due this month and a visible 10% received-income safety buffer; exact same-currency/date/amount Plan and loan dues are counted once. It is an estimate, not a guarantee, and must say that missing essential costs or incomplete records can change the result.
- `coachCategoryPrefs`: category id + currency scope, flexibility classification, protected flag, optional user note.
- `coachFeedback[]`: recommendation fingerprint, goal id, category id, action (accepted/edited/not-now/not-suitable), chosen value if edited, date, optional reason.
- `coachSnapshots[]` (only if needed for explainable historical comparison): period, currency, input-data fingerprint, calculated metrics and algorithm version. Prefer deriving metrics on demand if performance allows; do not store copies of transactions.

Never store account credentials or send these records outside the device. Migration must preserve all existing entries and settings. Backup/restore tests must cover v10 to v11 and older supported formats. Undo must restore goal definitions and allocation events exactly.

## 9. User experience

Keep the coach inside Plan so the person can move between due items, limits and goals without learning another section. The coach area should show:
1. Goal progress and this period's target;
2. “What your last six months show” with a tap-through explanation;
3. a short list of suggested changes;
4. protected expenses and commitments;
5. a scenario comparison and a monthly review.

Use plain, concise language. In the Persian build, all visible strings must be Persian, dates Jalali, digits Persian, and money labels consistently تومان/ریال according to the selected currency. Keep calculations in the app's canonical stored unit and convert only at the existing display/input boundary. No English technical labels in the user-facing UI.

Do not add a new top-level tab in the first release. Do not block or lengthen the ordinary expense-entry flow.

## 10. Architecture

Implement a deterministic, pure JavaScript analysis module with no network dependency:
- data adapter: reads existing Tally records and calls/reuses canonical Summary/Plan aggregators;
- analysis engine: computes six-month metrics and confidence;
- planning engine: calculates goal targets, constraints and scenarios;
- recommendation engine: ranks explainable suggestions;
- persistence adapter: saves only goals, preferences, feedback and optional compact snapshots;
- UI: renders results and collects explicit decisions.

Keep calculations independent from DOM and localStorage so they can be unit-tested with fixtures. The first release does not require an LLM. A future on-device language model may explain already-computed results, but it may not invent calculations, write data, access the network or bypass confirmation.

## 11. Delivery plan

### 1.8.0 — Financial coach foundation (minor, data v11)
1. Audit the actual data model, Summary's `eachSpend()`, income aggregation, Plan due/paid logic, currency representation and migration chain.
2. Add pure analysis functions and fixtures; verify totals match Summary for identical periods.
3. Add six-month baseline, coverage and confidence.
4. Add multiple goals with independent virtual envelopes, percentage/fixed/both target semantics, allocation history and migration.
5. Add protected category preferences and explainable proposed limits.
6. Add scenario calculation with commitments and a safety buffer.
7. Add the Plan coach area, Persian copy and accessible states.
8. Add adaptive feedback and monthly review.
9. Run backup/restore, migration, regression, performance and phone tests before release.

### 1.8.x — Coach polish
- tune recommendation ranking from real use and explicit feedback;
- improve missing-data explanations and scenario readability;
- add small usability fixes without adding automatic actions.

### Later, separate design round
- optional user-entered gold quantity/price linked to the asset ledger;
- optional on-device conversational explanation, only if it can remain private, offline and subordinate to deterministic calculations;
- additional goal types and more sophisticated pay-period support.

## 12. Acceptance tests

- For a fixed fixture, coach spending totals equal Summary and limits totals exactly.
- Transfers, loan principal and balance fixes do not become spending; charges/write-offs follow Summary rules.
- Each currency is calculated separately.
- Missing months are not silently treated as zero.
- Six-month median and average are correct with outlier months.
- Current month-to-date is not mixed into completed-month averages.
- Both target inputs on one goal produce the greater target, never their sum; percentage uses received income only.
- Several active goals coexist, each has an independent virtual balance, target, currency and progress percentage.
- Allocation events increase only the selected goal's virtual balance; releases cannot exceed that goal's current balance.
- Allocations cannot be added beyond unallocated cash in that currency; all goal allocations are aggregated across active, paused and completed goals.
- Different currencies never mix in goal balances, cash availability or feasibility checks.
- Goal currency cannot be changed after the first allocation event.
- Goal allocations never create transactions, change account balances, or increase net worth; deleting an allocated goal is blocked.
- Pausing and completing a goal preserve its allocation; completed goals cannot receive new allocations but can release existing ones.
- Goal create/edit/allocate/release/pause/complete/delete actions are undoable and survive backup/restore.
- Zero/negative income, variable income, no income, and target greater than feasible funds are handled without NaN or misleading negative amounts.
- Due items, paid plans and posted transactions are not double-counted.
- Protected categories are never recommended for cuts unless the user explicitly changes their classification.
- A nominal increase alone never produces a “you spent more units” claim.
- Accept/edit/reject feedback persists through backup/restore and changes future recommendations as specified.
- No entry, transfer, limit or account balance changes without explicit confirmation.
- All analysis works in airplane mode and no network permission or remote request is introduced.
- Old-format notebooks migrate without loss; rollback/restore tests preserve v10 data.
- Persian UI uses Jalali dates, Persian digits and correct toman/rial display.
