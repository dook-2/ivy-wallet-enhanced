# Ivy Wallet Enhanced — Feature Specification

Status: approved implementation specification
Target branch: `feature/daily-statements-reminders`
Platform: Android
Baseline: existing Ivy Wallet modular Kotlin/Jetpack Compose application

## Product decisions

- Fork and extend the existing Ivy Wallet codebase; preserve existing wallet functionality.
- Native Android application using the existing Kotlin, Jetpack Compose, Room, DataStore, Coroutines/Flow and Hilt stack wherever compatible.
- Offline-first: Room is the authoritative local store for financial records.
- Cloud scope for the first release is encrypted backup and manual restoration only. Multi-device live synchronisation is explicitly out of scope.
- Default currency is GHS (GH₵), while preserving support for multiple currencies if the existing app supports them.
- Expense reminders use fixed three-hour intervals within user-configurable active hours and selected days.
- Daily statement generation time is configurable by the user. Initial default: 00:05 local device time, generating the previous local calendar day's statement.

## Daily statements

Each daily statement is derived from the underlying transaction and account records; it must not maintain independently editable financial totals.

Required fields:
- statement date and timezone identifier;
- generation timestamp and generation status;
- opening and closing balance per account;
- total income and total expenditure for the statement period;
- category-level expenditure totals;
- transaction count and transaction detail references;
- total income and expenditure, each with a per-account breakdown;
- transfer totals and individual source-to-destination transfer details;
- end-of-day outstanding debts split into receivables (owed to the user) and payables (owed by the user);
- planned payments split into upcoming, due, overdue, and completed states, with due dates and linked accounts where available.

Daily statement presentation separates **daily cash flow** from **end-of-day obligations**. Outstanding debt balances and unpaid planned payments are not added to daily expenditure. A planned payment contributes to expenditure only when Ivy's authoritative transaction ledger records it as an actual expense. Debt balances and repayments must follow the existing loan and loan-record semantics; the statement must not infer payments from a loan's original amount alone.

Per-account reporting:
- income and expenses are shown as both global totals and account-level subtotals;
- transfers are shown as outgoing and incoming movements, with source/destination account labels; they are excluded from income and expenditure;
- currencies remain separate, including transfer legs when source and destination currencies differ;
- each account reconciles as opening + income - expenses - transfers out + transfers in = closing, using the actual destination amount for the receiving account.

Accounting rules:
1. Store monetary values as integer minor units (pesewas for GHS) or the existing exact-money representation. Do not introduce binary floating-point arithmetic for money.
2. Income increases the relevant account balance.
3. Expense decreases the relevant account balance.
4. Transfers between accounts update both accounts but are excluded from income and expenditure totals.
5. Do not sum unlike currencies without an explicit conversion rate and conversion timestamp.
6. A backdated, edited, or deleted transaction invalidates and recalculates every affected statement.
7. Statement generation must be idempotent: one logical statement per local calendar date and timezone.
8. Missed statement generation must be caught up when the app next runs or its scheduler next executes.
9. Keep the source transaction records authoritative. A stored statement may cache calculated output, but it must be reproducible from source records.

Statement period: local calendar day [00:00:00, next day 00:00:00), using the configured device timezone at the time of calculation. Preserve the timezone identifier used for the statement so daylight-saving/timezone changes do not silently redefine a historical report.

## Expense reminders

Default interval: 3 hours. The interval is fixed relative to the configured daily schedule, not relative to the last transaction or the time Android happens to deliver a notification.

User settings:
- enabled/disabled;
- interval (default 3 hours);
- active start and end times;
- selected days of week;
- snooze duration;
- pause for the current day.

Implementation guidance:
- Use AlarmManager for user-visible clock-based reminders; use inexact alarms by default.
- Request exact-alarm access only if a tested product requirement makes exact delivery essential.
- Handle Android notification runtime permission and notification channel creation.
- Recalculate schedules after boot, timezone changes, time changes, and settings changes.
- Prevent duplicate pending intents/notifications.
- Explain that Android battery management may delay inexact alarms.

## Statement scheduler

- User-configurable local generation time; default 00:05.
- Schedule generation for the previous completed local calendar day.
- Use a resilient scheduler and idempotent generation so delayed execution cannot create duplicate statements.
- Recover missed days on app launch/resume.
- A generation-time setting change affects future scheduling only; it does not alter historical statement periods.
- Notify the user when a statement is ready, subject to notification permission.

## Backup and restoration

V1 includes:
- manual encrypted backup creation;
- upload through a user-selected cloud destination/provider;
- backup metadata and version history;
- integrity verification before restore;
- manual restore with a clear warning that restore replaces or merges local data according to an explicit, tested policy.

Security requirements:
- Encrypt backup payloads before upload using authenticated encryption.
- Generate a unique nonce/IV per encryption operation.
- Protect encryption keys with Android Keystore; never upload raw key material.
- Verify authentication tag and checksum before accepting a backup.
- Do not log financial records, backup secrets, credentials, or encryption keys.
- Document recovery/key-loss limitations clearly.

Automatic multi-device synchronisation is not part of V1.

## Proposed module boundaries

Follow existing project conventions and module graph. Prefer a dedicated feature module for statements and a small shared/domain layer for statement calculations. Keep reminder scheduling in an Android-facing implementation layer; keep schedule calculation and settings models independently testable. Reuse existing account, transaction, category and repository abstractions rather than duplicating them.

Potential components (adapt names to actual repository conventions):
- statement domain models and calculation use cases;
- statement repository backed by existing transaction/account repositories;
- Room persistence only for statement metadata/cache if needed;
- Compose statement list, detail and settings screens;
- reminder preferences in DataStore;
- AlarmManager scheduler and BroadcastReceiver;
- statement generation worker/scheduler with catch-up logic;
- encrypted backup export/import service.

## Acceptance criteria

### Accounting and statements
- Expense reduces only its selected account balance and contributes to expenditure once.
- Income increases its selected account balance and contributes to income once.
- Transfer changes source and destination balances by equal and opposite amounts and contributes zero to income and expenditure.
- Daily opening + income - expenditure, adjusted for net transfers at account level, reconciles to closing balances.
- Backdated and edited transactions update all affected statements.
- Re-running generation for the same date does not duplicate the statement.
- Multi-currency totals remain separated unless an explicit conversion is applied.

### Reminders and scheduling
- Fixed three-hour reminders are calculated from configured active hours.
- Settings changes replace old alarms rather than leaving duplicate schedules.
- Reboot/timezone/time changes restore a correct schedule.
- Denied notification permission is handled without crashing and is explained in settings.
- Missed statement dates are recovered without duplicates.

### Backup
- Invalid or tampered backups are rejected.
- Restore does not proceed until integrity and decryption checks pass.
- Core financial operations remain available offline.

## Repository safety and implementation constraints

- Preserve the existing application ID for the current product until a deliberate migration/branding decision is made; use a distinct debug/application suffix for development.
- Never commit signing keys, passwords, API tokens, service-account files or other secrets.
- Remove hardcoded signing credentials from build scripts and use local ignored properties or CI secrets.
- Do not change existing database schemas without a versioned Room migration and migration tests.
- Add unit tests for money arithmetic, statement boundaries, transfers, timezone boundaries, scheduling and idempotency.
- Run the existing baseline build and tests before feature changes, then run targeted tests and the full available verification suite.
- GPL-3.0 obligations and attribution must be preserved for distributed derivative builds.

## Implementation sequence

1. Baseline repository/build/security audit.
2. Map existing account, transaction, category, database, navigation and settings abstractions.
3. Implement and test pure statement calculation logic.
4. Add statement persistence/cache and Compose UI.
5. Implement fixed-interval reminders and configurable statement scheduling.
6. Implement encrypted manual backup/restore.
7. Run migration, accounting, scheduler, security and regression tests.
8. Produce a signed release only through user-controlled signing secrets; produce a debug APK for installation testing.

This document records the agreed product scope. It is not evidence that the features have already been implemented or tested.

## Encrypted manual backup and restore

V1 uses portable, passphrase-protected backup files. Backup files are created on demand and restored manually; this is not live cloud synchronization.

- Export creates an `.ivybackup` file. The existing Ivy backup serializer and ZIP archive format are retained inside the encrypted envelope for data compatibility.
- The user enters and confirms a passphrase of at least 12 characters. The app does not store the passphrase and cannot recover it.
- Encryption uses AES-256-GCM with a 128-bit authentication tag, a fresh 16-byte random salt, and a fresh 12-byte nonce for every backup.
- The encryption key is derived with PBKDF2-HMAC-SHA-256 using 600,000 iterations. The format header is authenticated as GCM additional authenticated data.
- Restore decrypts to a private temporary archive and passes it to the existing Ivy importer only after GCM authentication succeeds. A wrong passphrase or modified ciphertext must not reach the importer.
- Temporary plaintext archives are created in the app's private no-backup directory and deleted after success or failure. Deletion is not represented as guaranteed physical secure erasure on flash storage.
- Existing unencrypted `.zip` and legacy JSON imports remain supported for backward compatibility. New exports use the encrypted format.
- The encrypted file can be moved between devices, but restoring it requires the exact passphrase. Users should store that passphrase separately from the backup file.
