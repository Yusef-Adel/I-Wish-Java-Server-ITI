# F09 recipient notification and greeting video

F09 consumes the completion records and notifications that F08 will create. It implements the existing `/api/notifications`, mark-read, `/api/gifts/{id}`, greeting upload and private media routes; it does not detect funding or create completion events at app startup. The server controllers expose `registerRoutes(Router)` for the application composition root.

`NotificationsController` reads the authenticated user's stored inbox with ascending-ID cursor pagination. `GiftsRepository` authorizes a completion's recipient or any distinct contributor independently of current friendship, and returns every contributor. The gift response adds `wishName`, `recipientId` and `canUploadVideo` for the desktop view; F08 should preserve these database relationships instead of constructing an arbitrary payload.

The JavaFX recipient sees the bundled two-second greeting after opening an authorized completed gift. The contributor has no greeting-upload action in the current desktop screen. The media setup below documents the existing optional HTTP endpoints and private uploaded files.

## Media setup

Set server-only `IWISH_MEDIA_DIR` to a writable private directory outside web/static roots. Default: `data/media` relative to the server working directory. No DB account needs FILE privileges. The server stores random filenames and metadata in existing `media_assets`; user-supplied paths and remote URLs are never accepted. Back up the directory together with MySQL metadata. No schema migration or ffmpeg installation is needed.

Uploads are raw `video/mp4`, 1..20 MiB, positive duration up to 60 seconds (fractional duration rounded upward in metadata). The bounded JDK parser accepts conventional nonfragmented MP4 containing one nonempty H.264 `avc1` video track (Baseline/Main/High, four-byte NAL lengths, up to4096 pixels per side) plus optional AAC-LC mono/stereo audio. It validates box bounds, self-contained data references, track/movie/sample timebases and durations, sample/chunk tables, AVC parameter sets and sample NAL framing inside media data. Fragmented/encrypted/external-reference/unsupported-codec files are rejected. This is container/structure validation, not decoding, transcoding or a guarantee that a damaged compressed frame can be played.

The completion row is locked while attaching the first video. Files stage in a temporary path, validate, then move atomically before the same transaction commits metadata; concurrent uploads return one success and VIDEO_ALREADY_SET for the others. Failed uploads clean their temp/target files. A lost commit acknowledgement keeps bytes if metadata may have committed; later successful uploads remove unreferenced generated files older than24 hours, plus abandoned upload parts. The private media directory must be writable only by the server account. Never add real uploaded videos to Git.

Every download rechecks gift authorization and refuses missing/changed/symlink/invalid storage paths. It streams the whole MP4 with its declared byte length. No Range API is promised. The current JavaFX recipient screen copies the bundled clip to a temporary file for playback and deletes it when leaving the screen or signing out. No token appears in a media URL. Playback requires the platform's JavaFX H.264/AAC codecs; unavailable codecs produce a recoverable message rather than hiding a failed media check.

## Development before F08 lands

On an isolated development DB, register `demo_recipient` and `demo_contributor` through real F01, then explicitly run `database/dev-f09-gift.sql` as one batch. Stop and roll back on any SQL error. It inserts a clearly fictional funded wish, contribution, completion and notices for those users, with no usable account passwords or sessions in the script. It is not a migration and must never run automatically or against real users. Each execution intentionally creates another development gift. The fixture creates a wishlist for the fictional recipient or reopens their existing deleted list when needed. The recipient opens their notification and can play the bundled clip immediately. Without manually seeded/F08-completed gifts, an empty inbox is the correct state.

## Tests

Normal `./mvnw clean verify` covers malformed MP4 structures/durations/codecs/sample counts and unsafe storage paths. With isolated MySQL settings and `IWISH_DB_INTEGRATION=true`, `GiftsIntegrationTest` uses real hashed sessions and checks inbox ownership/cursors/read replay, completion privacy, all contributors, invalid and declared/chunked oversized uploads, cleanup, media round-trip and concurrent first-wins attachment. It creates only random fictional fixtures and deletes its rows afterward; it never truncates tables.

The tiny generated MP4 under server test resources is original synthesized test media, not a reusable real greeting or a runtime dependency. Client test fixtures likewise never authenticate production users. Windows playback and multi-machine demonstration remain separate acceptance checks.
