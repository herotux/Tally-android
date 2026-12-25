# ChobKhat Goals — architecture foundation

## Product boundary

Goals is a first-class ChobKhat feature, not part of SHWEN. The first implementation is local-first and works without an account, backend, analytics, or network permission.

## Layers

- `goals/domain`: pure Kotlin models and deterministic progress rules. No Android, Compose, Room, billing, or network dependencies.
- `goals/data`: Room persistence and repository mapping. Stored in a dedicated database for an isolated first delivery; future migrations can move it into the main database without changing the domain API.
- `goals/ui`: Compose screens. UI calls the repository and displays engine results; it must not calculate progress itself.
- `planner`: independent task, note and shopping-list workflows; records can optionally reference a goal without depending on the goals UI.
- Future extraction candidates: `goals-visualization`, `goals-subscription`, and `goals-billing`.

The packages are deliberately separated now. Extracting them into Gradle modules should happen after the domain/data contracts stabilize, rather than adding Gradle module overhead before the feature's first tests and migration strategy are proven.

## Progress semantics

Progress is never inferred from completed tasks alone:

- Outcome progress is the weighted average of measurable key results.
- Execution progress is the weighted completion ratio of actions.
- If no key result exists, outcome progress is unknown, not zero.
- The combined/result progress is currently the outcome progress. Execution remains a separate signal.
- Numeric metrics normalize from start to target; Boolean and milestone metrics are 0 or 100%; habit metrics normalize current against target.
- Weights must be positive to contribute. Each metric/action is clamped to 0–100%.

This avoids the misleading situation where many small tasks are complete while the actual goal has not moved.

## Data model

- Goal: title, description, parent link, status, weight and optional start/deadline.
- Key result: numeric, milestone, Boolean or habit measurement, with target/current values and weight.
- Action: a concrete step with completion state, weight and optional due day.
- Planner task: independent task with optional goal link, due day, priority, completion state and an optional due-day reminder.
- Note: title/body with optional goal link; editing preserves its identity.
- Shopping list and item: list grouping, decimal quantity/unit, estimated and actual unit price, and purchase state with the linked financial transaction ID. Deleting a list cascades only to its own items; deleting a goal unlinks planner records rather than deleting them.

All records use generated UUIDs. Child records cascade-delete with their owning goal. The schema is versioned independently.

## Subscription boundary

Do not couple goal data or the core engine to billing. A future entitlement provider should gate premium capabilities (advanced templates, planning analysis, additional visualizations, reports, collaboration) while keeping user-created goals readable and exportable after subscription expiry. No billing SDK, server validation, or online dependency is introduced in this foundation.

## Implemented in the current feature branch

- Selectable radial mandala view with root-goal selection and drill-down through nested goal levels.
- Recursive goal hierarchy in the list view; completed and archived goals remain stored and visible.
- Free entitlement boundary: one active root goal at a time; completed/archived goals and nested subgoals are not counted against the limit. The Room repository enforces the limit transactionally.
- Separate planner destinations for tasks, notes, shopping lists and goal reports.
- Tasks can be edited with a Jalali due date, three priority levels and an optional 9 AM local reminder. Reminder alarms are restored after reboot/app replacement.
- Shopping items track decimal quantities, estimated and actual unit prices, and explicit purchase confirmation.
- A confirmed purchase creates an expense transaction and updates the selected account balance. The transaction contains the shopping item ID; retries look up that ID before inserting, preventing a second debit if the app stops between the financial DB write and planner DB update.
- Goal reports show outcome progress separately from action execution progress.
- Daily progress snapshots are persisted locally (one sample per goal/day) with a schema 3→4 migration; deleting a goal cascades only its own history.
- Reports render separate outcome/execution trend lines and a transparent least-squares pace projection. Forecasts require at least three distinct outcome samples and a positive trend; the UI labels confidence by sample count and never invents a probability.
- Rule-based feedback flags overdue goals, execution/result divergence, and a projected finish after the target date.
- Planner section navigation uses horizontally scrollable compact chips; task/note switching and goal list/mandala switching use consistent compact selection controls.
- Room schema migrations 1→2 and 2→3 preserve existing goal/planner data while adding reminder and purchase-link fields.

## Not implemented yet

- Subscription purchase, entitlement validation, restore purchases and an actual billing adapter. Premium capabilities are defined and the advanced analytics area is marked as subscription-only, but no payment can be made or unlocked in this branch yet.
- Premium multi-goal comparisons, recurring-pattern detection, automated plan revision suggestions and scheduled review reports. Basic historical trends, pace projection and transparent rule-based feedback are implemented.
- Calendar integration and configurable reminder time/repeat rules.
- Linking existing planner records to a different goal after creation.
- Export/import and backup integration for the goals database.

## Privacy and financial linking

The initial Goals database is local. Future integration with ChobKhat accounts and transactions must be read-only by default and must never create, edit, or transfer money automatically. Any automatic contribution recognition must be transparent, user-configurable and reversible.
