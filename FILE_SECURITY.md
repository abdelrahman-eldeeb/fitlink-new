# FitLink — File and Media Security

What the application does with files today, what it must do before real uploads
exist, and the SSRF audit.

Companion to [SECURITY_ARCHITECTURE.md](SECURITY_ARCHITECTURE.md). Written
2026-08-30 as Phase 6 of the security brief, whose definition of done for this
area is *documented / defined / audited* rather than implemented — object
storage does not exist and building it was not the task.

---

## 1. The state of things, accurately

Every previous document in this repository says FitLink has no file upload.
That is true of the architecture and false of the data.

| Kind | How it is stored | Reachable by |
|---|---|---|
| **Coach certifications** (training + nutrition) | Base64 `data:` URL in `coach_certifications.pdf_data`, an unbounded `TEXT` column | **Anonymous** — `POST /api/auth/register/coach`, and authenticated coaches |
| Profile photo | `users.profile_image_url` — a URL string | Anonymous at registration; the owner thereafter |
| Coach photo | `coach_profiles.photo_image` — a URL string | The coach |
| Gym cover | `gyms.cover_image` — a URL string | The gym manager |
| 360 panorama | `gym_areas.panorama_image` — a URL string | The gym manager |
| Google Maps link | `gyms.google_maps_url` — a URL string | The gym manager |

So there are two distinct things, and conflating them is what let the first one
go unnoticed:

- **Certifications are a real upload.** Bytes arrive from the client and are
  persisted. That it travels as a JSON string rather than `multipart/form-data`
  changes nothing about what it is.
- **The rest are pointers.** Nothing is stored but a string, and nothing fetches
  it server-side. They are still attack surface, because a browser resolves
  them.

## 2. What was fixed, and what it was

### The unbounded anonymous write

`POST /api/auth/register/coach` is public — it has to be, it is how a coach
signs up. It accepted `certificationPdf` as an arbitrarily long base64 string
and wrote it straight into a `TEXT` column. **No size limit existed anywhere in
the stack:** Spring Boot places no ceiling on a JSON request body by default and
none was configured. An anonymous caller could fill the database, repeatedly,
with no account.

[`StoredDocumentPolicy`](src/main/java/com/example/fitlink/common/validation/StoredDocumentPolicy.java)
now caps the decoded document at **5 MB**, checked against the encoded length
*before* decoding so an enormous string is refused without allocating a decoded
copy of it.

### Type confusion

A `data:` URL states its own MIME type and the sender writes it. A file
declaring `application/pdf` whose bytes begin `<script>` is a stored-XSS payload
waiting for something to render it as HTML — and the thing that will try is an
administrator's browser, during document review, which is the one session in the
system worth stealing.

The policy therefore checks the **file's own signature** against the declared
type: `%PDF-`, the PNG magic number, `FF D8 FF` for JPEG, `RIFF` for WebP.
Anything else is refused, including every type that is not a document
(`text/html`, `image/svg+xml`, `application/javascript` — SVG in particular
being a script container that browsers treat as an image).

### Script schemes in pointer fields

Nothing validated the URL fields. `javascript:alert(document.cookie)` is a
perfectly good string, and a coach's photo is rendered to every client browsing
coaches.
[`StoredUrlPolicy`](src/main/java/com/example/fitlink/common/validation/StoredUrlPolicy.java)
restricts them to `http`/`https`.

The frontend may well be careful today. That is not a reason to store the
payload: the database is the durable part, and the next screen to render the
field inherits the bug.

### Addresses inside the infrastructure

The same policy refuses loopback, RFC 1918 and the cloud metadata endpoints
(`169.254.169.254`, `metadata.google.internal`).

**This guards a fetch that does not happen yet**, and that is deliberate. A
thumbnailer, a link preview, an image proxy or a PDF export embedding a coach
photo would each turn a stored `http://169.254.169.254/latest/meta-data/` into
credential theft — and none of those features would look like a security change
while it was being written.

> **Read this before adding the first server-side fetch.** `StoredUrlPolicy`
> matches literal hostnames; it does not resolve them. `evil.example.com` can
> resolve to `127.0.0.1`, and DNS can change between the check and the fetch.
> Whoever adds a fetch must resolve-and-check **at the point of fetch**, against
> the address actually connected to. This class is not that and cannot be made
> into it.

## 3. Closing the gaps this document opened

The first version of this file listed six open items. Five are now closed and
the sixth cannot be closed without object storage. Each was verified against a
running instance, not only in tests.

| Was open | Now |
|---|---|
| **No request-body ceiling** | [`RequestSizeLimitFilter`](src/main/java/com/example/fitlink/common/web/RequestSizeLimitFilter.java) refuses a declared `Content-Length` over 10 MB with **413**, at the very front of the chain. Note the trap it works around: `server.tomcat.max-http-form-post-size` *sounds* like this setting and does nothing here — it applies only to form-encoded bodies the container parses itself, never to JSON. Verified live: a 12 MB body → 413. |
| **No PDF structure parsing** | A PDF must carry `%%EOF` in its last 2 KB. Not a parser, but it refuses a file whose first five bytes were borrowed from a PDF and whose remainder is something else. Verified live: `%PDF-1.4 not really a pdf` → 409. |
| **No decompression-bomb defence** | Image dimensions are read from the header — PNG's IHDR, JPEG's start-of-frame segment — and capped at 12000 per side and 40 megapixels total. A PNG declaring 40000×40000 compresses to a few kilobytes and expands to about 6 GB of pixels: under the byte cap, fatal to whatever decodes it. Verified live: → 409. |
| **Polyglots** | A file matching more than one allowed signature is refused outright. `RIFF` also now has to be followed by `WEBP`, since `RIFF` alone is equally AVI and WAV. |
| **No proof every entry point validates** | **Solved structurally rather than by a test.** Validation moved into `@PrePersist`/`@PreUpdate` on the five entities that hold these fields, so Hibernate runs it on every insert and update. Service-level validation was correct and incomplete — it holds for the call sites that exist and says nothing about the next endpoint, admin tool or import script. Checked against the live database first: every existing row already conforms, so nothing stored becomes unsaveable. |
| **No malware scanning** | **Still open.** A well-formed PDF that exploits a reader is accepted, and no in-process check can tell. Object storage now exists (§4a), so a scanner can be added; `files.processing_status` is where its verdict goes. |
| **Documents live in the database** | **Closed 2026-09-30 (phase_bz).** New uploads go to Cloudflare R2; existing inline files are copied at startup. See §4a. |

**A limit worth knowing.** The size filter reads the *declared* `Content-Length`.
A chunked request declares nothing and this cannot stop one — the answer for
that is a limit at the Railway proxy, which sees the bytes before the
application does. This is defence in depth beneath that, not a replacement.

## 4. The target architecture — Cloudflare R2

**Built on 2026-09-30 — see §4a for what differs.** The original design follows:
the shape to build, and the constraints that make it worth
building rather than extending what exists.

### Storage model

A `files` table, and objects in R2 keyed by an opaque id:

| Column | Why |
|---|---|
| `id` | UUID. **The storage key.** Never a user-supplied filename — that is how path traversal and overwrite-someone-else's-file both happen. |
| `owner_user_id` | Who the file belongs to |
| `uploaded_by_user_id` | Who put it there. Not always the owner: an admin may attach to a coach's record, and the difference matters in an audit. |
| `resource_type` / `resource_id` | What it is attached to |
| `storage_key` | The R2 object key |
| `mime_type`, `size_bytes`, `sha256` | Declared and verified; the hash also deduplicates |
| `visibility` | `PUBLIC` or `PRIVATE`, **explicit, never defaulted** |
| `processing_status` | `PENDING` → `CLEAN` / `REJECTED`, so a file is not served before it is scanned |
| `created_at`, `deleted_at` | Soft delete: a certificate referenced by an approval decision must not vanish from the record |

Original filenames may be *stored* for display. They must never be a path.

### Public and private

Classification is a decision, not an accident. Anything not explicitly public is
private.

| Private | Public |
|---|---|
| Coach certificates, ID documents | Coach profile photo |
| Health notes, progress photos | Gym cover image |
| Client diet-plan PDFs | 360 panoramas |
| Anything attached to a dispute | Hero slides |

A file's classification must be set at upload from the *resource type*, not
from a flag the client sends.

### Access

```
  GET /api/files/{id}
        ↓  RoleGuard        — may this kind of account ask at all?
        ↓  OwnershipGuard   — is this file theirs, or are they a party to it?
        ↓  short-lived signed R2 URL (minutes), 302
```

**The frontend never receives R2 credentials.** Not an access key, not a
long-lived signed URL, not a bucket name it could enumerate. The bucket is
private; every private read is a fresh signature issued after an authorization
check.

Public assets may be served from R2's public bucket or a CDN domain directly,
because there is nothing to check.

### Validation at upload

Everything in `StoredDocumentPolicy` today — size, signature, PDF trailer,
image dimensions, polyglot rejection — plus what only becomes possible with a
real pipeline: streaming size enforcement before the bytes are buffered;
malware scanning between `PENDING` and `CLEAN`; and re-encoding images to strip
EXIF, which otherwise carries the GPS coordinates of a client's progress
photo.

## 4a. What was built — phase_bz, 2026-09-30

§4 is built, with the differences listed here. Code: `file/` (FilePurpose,
StoredFile, FileStorageService, ImageMetadataStripper, InlineFileMigrator) and
`provider/storage/` (R2StorageProvider, R2StorageConfig). Migration:
`db/phase_bz_object_storage.sql`.

**Two buckets, not one.** R2 has no per-object ACL, so PUBLIC and PRIVATE are
separate buckets (`fitlink-dev-public` / `fitlink-dev-private` in development;
production gets its own pair and its own token). A private object cannot be made
public by a wrong header — it is in a bucket nothing serves.

**Classification** (`FilePurpose`, repeated in `chk_files_visibility`):

| Private — 15-minute signed URL | Public — permanent URL |
|---|---|
| Coach certificates (bytes kept after delete) | Coach profile photo |
| Health-note PDFs | Gym cover |
| Portfolio (transformation) photos — other people's bodies, shared on consent | Gym panoramas |
| Penalty-appeal evidence (bytes kept after delete) | Hero slides, banners |

**The API did not change shape.** Screens still send a base64 data URL in the
JSON body; the response field that used to echo it back now holds a URL.
Certificate and admin-document responses gained `contentType`, because the URL
no longer says whether it is a picture or a PDF.

**Differences from §4, and why:**
- **No `storage_key` column.** The key is `<id>.<ext>`, derived from the id and
  the verified type — nothing to store, nothing to get out of step.
- **No `resource_type` / `resource_id`.** The link is a `*_file_id` foreign key on
  the resource (unique, so a file belongs to one slot); `purpose` says what kind.
- **No `GET /api/files/{id}` redirect endpoint.** The endpoint that already
  authorises the resource (a certificate list, a health note) signs the URL while
  building its response. A generic file endpoint would have to re-derive each
  resource's access rule; embedding the signature reuses the rule that exists.
  A screen opened again gets a fresh URL.
- **`processing_status` has one value, `VALIDATED`**: passed StoredDocumentPolicy
  and had metadata stripped. Not malware-scanned (§3).
- **Metadata is stripped by editing bytes, not re-encoding** — no quality loss,
  no full decode, and WebP works (Java cannot encode it). JPEG keeps only its
  orientation; everything after end-of-image (phone motion photos, gain maps) is
  dropped; APP2 is kept only as an ICC profile. PNG loses text/eXIf/tIME chunks;
  WebP loses EXIF/XMP.
- **Uploads are refused (503) when storage is not configured** rather than kept
  somewhere that does not persist. Production refuses to boot without the six
  R2 settings, or with an `r2.dev` public URL (rate-limited, not for production).

**Newly validated on the way:** health-note PDFs, portfolio photos, penalty
evidence and hero slides had no validation at all before this — any bytes, any
type. All uploads now go through the same checks.

**Still open after phase_bz** (from the targeted security review, 2026-09-30):
- **Anonymous coach sign-up — rate-limited 2026-09-30.** `CoachSignupLimiter`:
  5 successful coach sign-ups per IP per hour (429 after; failures do not count,
  since a failed sign-up leaves no file). In memory, per instance.
- **Rejected certificates are deleted after 30 days (phase_ca, 2026-09-30).**
  `RejectedCertificateSweeper`, daily 03:30: a certificate rejected by admin, or
  any certificate of a coach account rejected, loses its R2 object (and any
  inline copy) 30 days after `rejected_at`; the certificate and `files` rows
  stay with `bytes_removed_at` set, and the screens show "not available".
  Pending sign-ups are never touched; an upload younger than 30 days is not
  touched either. Still open: the chunked-body gap in §3.
- **PDF document metadata** (author, producer, XMP) is not stripped.
- **A `*_file_id` column is not constrained to its purpose** in the database;
  `FileStorageService` is the only writer, so this is defence in depth only.
- **A signed URL names the account id, private bucket and access-key id** — not
  the secret. Inherent to S3 signing; a separate read-only signing key would hide
  them.
- **Inline copies are kept** as the rollback path until the owner has checked the
  migrated files; a later phase clears the old TEXT columns.

## 5. The 360° tour

Built as phase_cb (2026-09-30, HANDOFF §0.000000000000000000). Panoramas and
their thumbnails are GYM_PANORAMA files in the **public** R2 bucket (served from
the bucket's own origin, not the app's), stored only through
FileStorageService (JPEG/PNG, 2:1, byte and pixel caps, metadata stripped).
Only admin writes a tour (`/api/admin/gyms/{gymId}/tour`); a DRAFT is readable
by admin and the gym's own manager only. Tour metadata is rows, never uploaded
JSON; admin-typed area names and labels reach the viewer as text (textContent,
or HTML-escaped where the viewer library builds HTML).

The one rule that matters, before anything is built:

> **User-supplied tour assets must never be served as same-origin trusted
> content.**

A panorama is an image and is harmless. Tour *metadata* is not: if a tour is
ever described by uploaded JSON, or if HTML/SVG can be uploaded as an asset,
serving it from the application's own origin gives an attacker script execution
in every viewer's session with the viewer's own token in `localStorage`.

- Serve tour assets from a **separate origin** (`assets.fitlink.app`, or the R2
  public bucket's own domain) so the same-origin policy does the work.
- Never serve uploaded content with a guessed or client-supplied
  `Content-Type`. `X-Content-Type-Options: nosniff` is already set application-wide.
- SVG is not an image for this purpose. It is a script container.
- If the backend ever fetches a remote tour asset, §2's fetch-time rule applies.

`StoredUrlPolicy` is wired into panorama creation now, so a `javascript:` or
metadata-address panorama cannot be stored while the rest is designed.

## 6. SSRF audit

**Result: no server-side request forgery risk in the current code.**

Method: every outbound HTTP construct in `src/main/java` —
`RestTemplate`, `WebClient`, `HttpClient`, `URI.create`, `new URL(`,
`openConnection`.

| Finding | |
|---|---|
| Outbound HTTP clients | **One.** `HttpClientConfig.fitnessProviderRestClient`, used only by the fitness providers. |
| Destinations | **Compile-time constants.** `https://www.strava.com/oauth/authorize`, `/oauth/token`, `/api/v3`. No caller-supplied component. |
| OAuth callback | `redirect_uri` is built from `fitlink.backend.base-url`, configuration rather than request input. |
| Webhooks | None exist. |
| Image/document fetching | **None.** No code fetches `profile_image_url`, `cover_image`, `panorama_image` or any other stored URL. |
| Timeouts | 5 s connect / 10 s read — present, and worth keeping for the reason the config comment gives. |

**Where it would appear.** Not from an attacker finding something today, but
from a feature: an image proxy, a thumbnailer, a link-preview card, a PDF export
that embeds a photo, a Google Calendar or Paymob integration that takes a
callback URL from a request. Each is a normal-looking task. The rule for all of
them is in §2's call-out: resolve, check the address, and re-check at fetch time.

## 7. Verification

| Covered | |
|---|---|
| `StoredDocumentPolicyTest` (29) | Oversized refused, at-limit accepted, empty refused; HTML claiming PDF refused; wrong signature both directions; `text/html`, `image/svg+xml`, `application/javascript` refused outright; malformed data URLs; PDF without a trailer; RIFF that is not WebP; PNG and JPEG dimension bombs, including one the per-side cap alone would miss |
| `StoredUrlPolicyTest` (25) | `javascript:`, `data:`, `file:`, `vbscript:` refused, including a leading-whitespace variant; loopback, RFC 1918 and both metadata hosts refused; the 172.16–31 block bounded correctly at both ends |
| Live instance | Each of the three new refusals driven end to end through the public registration endpoint: dimension bomb → 409, PDF without trailer → 409, 12 MB body → 413 |

**Coverage of the entry points** is no longer a test problem. The policies run
in `@PrePersist`/`@PreUpdate` on `CoachCertification`, `User`, `CoachProfile`,
`Gym` and `GymArea`, so a new endpoint, admin tool or import script writing one
of these fields is validated whether or not its author knew to call anything.
The service-level calls are kept as well, because failing at the API boundary
gives a better error than failing at flush.

**What is still not verified:** that a *new field* on one of those entities gets
added to its hook. That remains a human step, and it is the one place a reviewer
should look when a media column is added.
