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
- Planner task: independent task with optional goal link, due day, priority and completion state.
- Note: title/body with optional goal link; editing preserves its identity.
- Shopping list and item: list grouping, decimal quantity/unit, estimated and actual unit price, and purchase state. Deleting a list cascades only to its own items; deleting a goal unlinks planner records rather than deleting them.

All records use generated UUIDs. Child records cascade-delete with their owning goal. The schema is versioned independently.

## Subscription boundary

Do not couple goal data or the core engine to billing. A future entitlement provider should gate premium capabilities (advanced templates, planning analysis, additional visualizations, reports, collaboration) while keeping user-created goals readable and exportable after subscription expiry. No billing SDK, server validation, or online dependency is introduced in this foundation.

## Implemented in the current feature branch

- Selectable radial mandala view with root-goal selection and drill-down through nested goal levels.
- Recursive goal hierarchy in the list view.
- Separate planner destinations for tasks, notes and shopping lists.
- Shopping items track decimal quantities, units, estimated unit prices and purchase state; estimated totals are informational and never create financial transactions.
- Room schema migration 1→2 adds planner tables without dropping existing goal records.

## Not implemented yet

- Goal schedules, milestones and recurring habits UI.
- Financial account/transaction linking and automatic contribution matching.
- Risk analysis, plan revision suggestions and review cadence.
- Subscription purchase, entitlement validation and restore purchases.
- Task due-date/priority editor, reminders and calendar integration.
- Linking tasks/notes/shopping lists from their creation forms to a selected goal (storage supports optional goal links).
- Actual purchase price entry and explicit conversion of a shopping purchase into a financial transaction.
- Export/import and backup integration for the goals database.

## Privacy and financial linking

The initial Goals database is local. Future integration with ChobKhat accounts and transactions must be read-only by default and must never create, edit, or transfer money automatically. Any automatic contribution recognition must be transparent, user-configurable and reversible.
