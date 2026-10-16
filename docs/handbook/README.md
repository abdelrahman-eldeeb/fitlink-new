# FitLink Gym & Coach Partnership Handbook

A 9-page A4 brochure for gym owners, managers and coaches.

| File | What it is |
|---|---|
| `fitlink-partner-handbook.html` | The editable source. One `<section class="page">` per printed page. |
| `FitLink-Partner-Handbook.pdf` | The rendered handbook to share. |
| `shots/` | App screenshots used in it (see below). |
| `assets/` | Logo and cover photo, copied from `public/img/`. |

## Regenerate the PDF

After editing the HTML (needs internet for the IBM Plex Sans font):

```bash
cd /Users/deeebb/fitlink--frontend/docs/handbook && "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" --headless --no-pdf-header-footer --virtual-time-budget=10000 --print-to-pdf=FitLink-Partner-Handbook.pdf "file://$PWD/fitlink-partner-handbook.html"
```

Then open the PDF and check every page: text must not run into the footer line.

## Before sharing externally

Fill in the four placeholders on the last page (contact name and role, email,
phone, website). Nothing in the repository gave verified contact details, so
none were invented.

## Availability labels: keep them honest

Labels follow what the code actually does, not what a screen suggests:

- **Available**: works end to end in the current version.
- **Partially available**: works, with one part still being completed. In-app purchases are here because card payments run on a test gateway until Paymob is connected.
- **Interactive prototype**: the screen works, the service behind it does not. This is FitLink AI's chat: no AI is connected. Also the in-chat previews of the 14 AI concepts (`src/lib/ai/showcase/`), which run on fictional data and fixed rules. Uncommitted when this handbook was written; if they are dropped, remove that row and sentence (pages 6 and 8).
- **In development**: being built (card payments, Apple Health steps, coach view of shared health data).
- **Integration-ready**: built, waiting for the provider's API access (Strava, WHOOP).
- **Planned**: designed, not built (the 14 FitLink AI capabilities in `src/lib/ai/capabilities.ts`).

When a feature ships (card payments, Strava or WHOOP access, an AI capability),
update its label on pages 5, 6, 7 and 8. Also update the "pre-launch" wording on
the cover and page 8 at public launch.

Deliberately left out: payouts and money transfers to gyms and coaches, email
and SMS notifications (not connected), Google Calendar (not in the code), push
notifications (none), pricing and commission terms (not defined).

## Screenshots

- `welcome.png` is the real public Welcome screen.
- All the others are real app screens rendered with **sample content**: a fake
  session and a stubbed API, nothing from the database. The development
  database has too little data for good screenshots, and real accounts must not
  appear in a document given to outsiders. Every caption says so. Names, gyms
  and figures in them are fictitious.

Recipe (HANDOFF "zz harness"): a throwaway `zz-*.html` in the frontend root
seeds a session and stubs `window.fetch`. Serve it on port 5179, then capture
at 390×844 and 2× scale. Delete the harness afterwards.
