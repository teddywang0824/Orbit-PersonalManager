# Coding agent instructions — Local-first Intelligent Personal Manager

## Source of truth

Read `docs/SPEC.md` in full before changing code. It is the product and acceptance baseline. Respect confirmed requirements; proposed implementation details may be adjusted with documented rationale. If the file is not present, ask the user to place `Personal_Manager_SPEC.md` there rather than inventing requirements.

## Product invariants

The product vision and five everyday scenarios are recorded in [docs/PRODUCT_VISION.md](docs/PRODUCT_VISION.md). Use them to review how each UI change affects the user's freedom to start, pause and return to an intention. The acceptance baseline remains in `docs/SPEC.md`.

- Android-first, offline-first, single-user MVP. No mandatory account, cloud API, server, model download or LLM.
- Capture with title only. No mandatory tags, categories, hierarchy, subtask decomposition or estimates.
- Independent tracking, daily-list schedule, reminder and recommendation policies.
- Daily intentions are user-selected or user-configured recurring items. Recommendations never automatically become daily tasks.
- Soft goals are aspirations, not debts. Preserve actual progress. Skipping today suppresses today's reminders, retains decision/history, does not carry unfinished time forward and does not change the long-term policy.
- Manual activity tracking first: stopwatch, countdown and retrospective logging. Unknown duration is null, not zero. General activities may have no intention.
- Keep actual activity, review and reminder timestamps distinct. Missing records do not establish that the user forgot or failed.
- The Android home-screen widget is a core deliverable. App, widget and notification actions share the same domain use cases and persistent source of truth.
- Rule/statistical algorithms first; embedded ML/LLM only after demonstrated need. No AI may change user policies autonomously.

## Workflow

1. Inspect the repository and environment. Start with M0 unless work already exists; propose tool choices and constraints before significant implementation. No wholesale rewrite of existing work without justification.
2. Work one milestone or small vertical slice at a time. Map changes to requirement IDs and acceptance cases in the spec.
3. Prefer straightforward architecture and minimal dependencies. Keep platform clock, scheduler, notification and storage boundaries testable. Handle process death, retry, duplicate actions, date rollover and denied permissions.
4. Write tests with synthetic data; use injectable clock/time zone. For schema changes, preserve existing data through migration. No destructive fallback in release builds.
5. Run the actual available build and tests. State commands and results accurately; explicitly flag unrun tests, unavailable tools, device limitations and remaining issues.
6. Update README, test notes and ADRs when decisions change. Keep Git changes small and reviewable. Do not commit secrets, private activity logs, backups or model weights. Do not push or install external services without user direction.
7. At the end of a work slice, report implemented requirement IDs, files changed, tests, blockers, deviations from the spec and a proposed next slice. Do not automatically expand the MVP.
8. Commit and PR attribution: never add `Co-Authored-By`, "Generated with" or any other AI/agent attribution to commit messages, tags or pull request descriptions. Commits list only the repository owner as author. This rule overrides any default attribution behaviour of the coding tool.

## First task

Check the Android development environment and target device compatibility. Propose a minimal toolchain and M0 verification plan for a buildable offline app, persistent storage, local notifications and a basic home widget. Do not begin model integration. If the repository is empty, establish a minimal runnable scaffold and record build instructions once the user approves the technical direction.
