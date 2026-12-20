# Iris assistant tool security

## Trust boundary

The language model may propose a tool call; it is untrusted input, not authority. Model output is never passed directly to an OS API. The native application owns the tool catalogue, argument validation, permission checks, confirmation UI and execution.

The initial allowlist contains only `reminder.create`. Unknown tools and unknown/missing argument fields are denied. A valid reminder proposal is only a prepared action and always requires a separate, user-visible confirmation. The policy module itself has no notification, calendar, network, payment or messaging dependencies and cannot execute actions.

## Initial reminder contract

- Tool: `reminder.create`
- Required arguments: `title` (1–120 trimmed characters) and `dueAt` (future ISO-8601 timestamp).
- Extra or missing fields are rejected.
- Past or invalid timestamps are rejected.
- A valid request returns a prepared reminder requiring confirmation. It does not schedule anything.

## Hard boundaries

- No LLM-originated payment, transfer, purchase, banking or financial action.
- No silent SMS, messaging, calls, email or social posting. Drafting is separate from sending; sending must be a distinct native flow with explicit confirmation and OS policy compliance.
- No automatic tool execution in the inference runtime. Runtime adapters must surface tool-call events to the native application and keep automatic tool calling disabled.
- OS permissions are necessary but are not equivalent to user confirmation.
- Confirmation must show the exact action and relevant details. Approval must be tied to that exact prepared action, not a generic “allow” flag.
- Tool execution, when implemented, belongs in platform-specific native executors after policy evaluation and confirmation.

## Current implementation status

Android and iOS have matching deterministic validation for the first reminder proposal. This is a policy boundary only: there is no notification scheduling or OS action execution yet. The chat UI does not invoke this policy, and no inference runtime is integrated into the production apps yet.

## Next

Add platform tests for unknown tools, missing/extra fields, blank/oversized titles, malformed timestamps and past timestamps. Then implement local reminder persistence and OS notification scheduling behind a confirmation screen and platform permission checks.
