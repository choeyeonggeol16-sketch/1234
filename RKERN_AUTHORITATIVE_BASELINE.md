# RKern authoritative baseline — 2026-12-02

User-designated latest source and database uploads. This supersedes all earlier RKern source baselines. Future changes must use this source tree and subsequent verified changes derived from it, unless the user supplies a newer authoritative version. Do not deliver older packs or unsolicited separate files; commit changes to GitHub.

## Source — verified exact match

- Original archive: `src(20261202-045007).zip`
- SHA-256: `2363dcf7a8f03aa7ff6f376304bc546b83052bf9fff94bd7e0cc8bf02d89f653`
- Archive size: 18,945,796 bytes; CRC check passed.
- 1,703 files, including 1,692 Java files.
- Git source subtree: `rkern/src`, tree SHA `5f988f3a21294ab9ac2e9885307b51927e83a3d5`.
- Exact subtree hash computed from all uploaded source files matches commit `76c87d7b456fb85847f736d64c16e2e789a0d282`. No old source was substituted.
- Original ZIP bytes are not separately stored in GitHub; the extracted source is already present exactly.

## Database — user upload is authoritative, NOT yet uploaded to GitHub

- Original archive: `sql(1).zip`
- SHA-256: `f47a6d59f0761513278f5daefc12e1e1e19794cf54f7365804d357b7c339f826`
- Archive size: 2,869,996 bytes; CRC check passed.
- Contains `sql/net.sql`, 37,938,324 bytes.
- SQL Git blob SHA: `79cf57a91c91e39f5dbb08eb0b7f6b20907abe9d`.
- This differs from the historical repository SQL. Do not use the historical `database/Net.sql` as the new authoritative database. The uploaded dump contains account and character data and has not been published to this public repository; direct archive upload is unavailable via the current connection. Keep the original authoritative upload separate and do not silently substitute an old SQL file.

No additional production changes were made. Full integrated Java build and live server validation are not established by the archive/tree checks.
