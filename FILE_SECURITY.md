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

## 3. What is still open on documents

Stated plainly, because a validator makes a field *look* handled.

| Gap | Consequence |
|---|---|
| **No request-body ceiling** | The 5 MB cap is applied after Jackson has parsed the body into memory. A 200 MB JSON body is still read before being rejected. The fix belongs at the proxy — set a body limit on Railway — or in a `Content-Length` filter. Tomcat's `max-http-form-post-size` does **not** apply to JSON. |
| **No malware scanning** | A well-formed PDF that exploits a reader is accepted. Needs an out-of-band scanner, which needs object storage first. |
| **No PDF structure parsing** | Signature checking proves the first five bytes, not that the document is safe or even complete. |
| **No decompression-bomb defence** | An image that decompresses to something enormous passes. Bounded today only because nothing server-side decodes these. |
| **Polyglots** | A file valid as both PDF and something else satisfies the signature check. Mitigated by never serving these with a guessed content type. |
| **Documents live in the database** | 5 MB rows in `TEXT` columns bloat backups and every `SELECT *`. Object storage is the answer, and it is the reason for the rest of this document. |

## 4. The target architecture — Cloudflare R2

Not built. This is the shape to build, and the constraints that make it worth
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

Everything in `StoredDocumentPolicy` today, plus what only becomes possible with
a real pipeline: streaming size enforcement before the bytes are buffered; image
dimension limits; PDF structure validation; malware scanning between `PENDING`
and `CLEAN`; re-encoding images to strip EXIF, which otherwise carries GPS
coordinates from a client's progress photo.

## 5. The 360° tour

The tour is **not functional and has not been tested** — stated by the project
owner, and the model here is written accordingly. `gym_areas.panorama_image` is
a URL string, `gym_area_links` join areas, and nothing else exists yet.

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
| `StoredDocumentPolicyTest` (21) | Oversized refused, at-limit accepted, empty refused; HTML claiming PDF refused; wrong signature both directions; `text/html`, `image/svg+xml`, `application/javascript` refused outright; malformed data URLs |
| `StoredUrlPolicyTest` (25) | `javascript:`, `data:`, `file:`, `vbscript:` refused, including a leading-whitespace variant; loopback, RFC 1918 and both metadata hosts refused; the 172.16–31 block bounded correctly at both ends |

**Not covered.** That the wiring is complete — the tests exercise the policies
directly, and nothing asserts that *every* entry point calls them. A new field
or a new endpoint accepting a document will not be caught. The equivalent of
`RolePolicyCoverageTest` for these validators does not exist, and a reflective
check that every URL-bearing DTO field is validated would be the right shape for
it.
