# Team collaboration + Stable/Beta editions

## Editions

Product flavors in `:ide-android` (dimension `edition`):

| | Stable | Beta |
|---|---|---|
| applicationId | `org.flash.codeflash` | `org.flash.codeflash.beta` |
| Label | CodeFlash | CodeFlash Beta (`src/beta/res`) |
| Icon | standard | badge variant (`ic_beta_badge` overlay) |
| versionName | 3.56.0 | 3.56.0-beta |
| versionCode | 179 | 179 |
| Deep-link scheme | `codeflash://` (legacy `codeassist://` still accepted) | `codeflash-beta://` |

Both install side by side with separate local data (distinct applicationId:
providers, documents provider, sandbox task affinity and file-provider
authority all derive from `${applicationId}` / `packageName`). Same account,
same Supabase project. Auth callbacks, store links, the OpenRouter return
link and team invite links are edition-scoped by scheme, so one edition
never steals the other's links.

**Required server config before sign-in works:** add
`codeflash://auth-callback` and `codeflash-beta://auth-callback` to the
Supabase project's `additional_redirect_urls` (keep the legacy
`codeassist://auth-callback` entry while old links circulate). Team invite
links are shared as `https://flash.deltadev.me/codeflash/team/invite/{token}`
(preview RPC: migration `027_team_invite_preview.sql`); the edition/legacy
schemes above are still accepted by the app.

CI (`apk.yml`) builds both editions: artifacts
`codeflash-stable-debug-apk`, `codeflash-beta-debug-apk`,
`codeflash-stable-release-unsigned-apk`, `codeflash-beta-release-unsigned-apk`.

## Feature flag

Team collaboration code ships in both editions. Reachability is the server
flag `team_collaboration` (`team_feature_flags`, migration
`025_team_collaboration.sql` — **not applied live by this change**):

- Default: enabled, audience `beta`, rollout 100 → Beta ON, Release OFF.
- Audiences: `beta` (edition claim), `all`, `verified`, `usernames`, plus a
  deterministic per-account rollout percent.
- Moderation screen → Team tab (admin/moderator only): toggle, audience,
  username list, rollout %, audit log, counts-only stats. Changes apply
  immediately (clients poll the flag every 30s and the row is published to
  Realtime); flag off hides entry points AND every team RPC rejects. Data is
  preserved.
- Honest boundary: the edition string is client-reported — a modified stable
  build could claim `beta`. Audience (verified/usernames/rollout) and all
  role enforcement are computed server-side. The beta audience is a rollout
  gate, not a security boundary.

## Roles & enforcement (database, every call)

Owner > Admin > Editor > Viewer. Viewer cannot edit even from a modified
client (`team_apply_ops`/`team_file_op` require editor+); kick/suspend take
effect on the next call (membership read live); private projects are
invisible to non-members (RLS + RPC checks); ownership transfer, invite by
username (accept/decline in-app) and expiring limited-use invite links
(token hash stored only). Owner/admin stats are counts only — no RPC reads
another team's code.

## Co-editing

Component-op OT (retain/insert/delete, `TeamOt`) with the server as single
sequencer: submit against a base version, conflict returns intervening ops,
client transforms and resubmits. Same-line concurrent edits merge;
insert-inside-delete survives. Offline edits queue per file
(`.codeflash/team-queue.json`) and merge on reconnect. Presence heartbeats
drive colored remote cursors/selections + name flags in the code canvas,
presence avatars, and follow-teammate. File create/delete/rename sync via
the op log; line comments with @mentions → notifications, resolve/reopen;
shared Local History with author avatar/name, compare and restore (restore
is a new op, never a history rewrite); activity log.

Transport note: tables are published to Supabase Realtime with channel
authorization (`team:{id}`, `team-project:{id}`, `team-flag` policies on
`realtime.messages`). The current client polls ops/presence/flag
(1.5s/3s/30s) with `opsSince` backfill, because commonMain has no websocket
stack; a missed realtime event can therefore never lose an edit.

## Tests

- `TeamOtTest` (store-api commonTest): TP1 convergence, named merge cases,
  offline-queue merge, 6000-round randomized convergence.
- `scripts/team_collaboration_db_assertions.sql` (wired into `local-db.yml`):
  flag defaults, stable rejection, invite/accept, outsider invisibility,
  viewer edit rejection, mention notification, OT conflict + converged
  snapshot, single-use link exhaustion, instant kick/suspend, owner
  protection, transfer, counts-only stats, flag-off rejection + data
  preservation, non-admin flag rejection, usernames audience, audit log.
- `scripts/check-i18n-parity.py`: EN/AR/JA parity (72 new `team_*` keys).

## Advanced team chat (029)

Migration `029_team_chat_advanced.sql`, applied live to the CodeFlash
Supabase project and verified with a rolled-back multi-account simulation
(`scripts/team_chat_advanced_db_assertions.sql`, also wired into
`local-db.yml`):

- **Attachments**: private Storage bucket `team-chat-attachments`
  (25 MiB/file), objects at `{teamId}/{messageId}/{filename}`. Storage RLS
  parses team/message from the path: active members read, only the message
  author uploads/replaces, author or Owner/Admin deletes. No public URL —
  signed URLs or authed download. Metadata
  (`team_discussion_attachments`, max 10/message) is registered by RPC only
  after the object exists, with the object's real size. Flow: post the
  message, then `uploadDiscussionAttachment` (body is still required by
  `team_discussion_post`).
- **Read receipts**: `team_discussion_read_receipts` returns every active
  member's `last_read_at` (kicked/suspended excluded); a member read a
  message when `lastReadAt >= message.createdAt`.
- **Edit history**: every real edit records the previous body in
  `team_discussion_message_edits`; `team_discussion_edit_history` and the
  table RLS allow the author or Owner/Admin only.
- **Search**: `team_discussion_search` — member-only, deleted excluded,
  filters text (case-insensitive substring, wildcards escaped), author,
  pinned-only, has-code (``` fence), optional project scope (null = all
  scopes), newest first, list-shaped results plus `attachmentCount`.

Every RPC re-checks the flag + live role (`team_require_role`); Storage RLS
uses the `team_rls_visible` backstop (edition cannot be known there), same
split as 025. Client surface: `TeamAttachment` / `TeamReadReceipt` /
`TeamMessageEdit` and the `discussionAttachments` /
`uploadDiscussionAttachment` / `deleteDiscussionAttachment` /
`discussionAttachmentSignedUrl` / `downloadDiscussionAttachment` /
`discussionReadReceipts` / `discussionEditHistory` / `searchDiscussion`
methods on `TeamCollaborationService`, mirrored as `UiTeam*` on
`TeamService`/`TeamBackend`.
