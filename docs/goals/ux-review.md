# ChobKhat Goals & Planner — UX review

## Review scope
This pass reviews the new Goals/Planner experience in the native Kotlin app. It is a source-level review of the affected flows, not a claim that every screen in the entire finance app has been usability-tested on a device.

## Problems found and changes made

| Before | UX risk | Change |
|---|---|---|
| Four equal-width Planner buttons | Persian labels become cramped on narrow phones; all sections compete equally | Horizontally scrollable selection chips with a clear selected state |
| Two large task/note buttons | Mode switching and the primary create action had equal visual weight | Compact mode chips plus one contextual primary action |
| Separate list/map-style buttons in Goals | Duplicate wording and inconsistent selection feedback | One consistent list/mandala chip pair |
| Report showed only static progress bars | No sense of direction, pace or why progress was off track | Separate outcome/execution metrics, history chart, pace forecast and plain-language insight |
| Forecast could be mistaken for a promise | Users might treat a linear trend as a guaranteed completion date | Require three distinct daily outcome samples, show confidence wording, and explain the current pace assumption |

## Visual system to preserve
- Existing ChobKhat emerald brand, restrained neutral surfaces and dark theme.
- Vazirmatn typography and Persian-first RTL layout.
- Compact cards with clear spacing; avoid turning every field into a large full-width button.
- Use color as a secondary signal, not the only way to communicate status.

## Analytics interaction rules
- Outcome progress and execution progress remain separate.
- A completed action never increases measured outcome progress by itself.
- Historical samples are local and daily; multiple changes on the same local day update that day's point rather than creating misleading duplicate points.
- The forecast is a least-squares pace projection, not a statistical probability or guarantee.
- If the user has too little history or a flat/declining trend, show that the forecast is unavailable instead of inventing a date.

## Remaining UX validation
- Verify touch targets, text wrapping and chart readability on narrow phones and large font settings.
- Verify light/dark contrast and RTL chart labels on a physical device.
- Conduct a separate full-app audit of home, transactions, accounts, due dates and settings before claiming the entire product has passed UX review.
