# Itadaki

A personal fork of [Mihon](https://github.com/mihonapp/mihon). It installs next to Mihon as
`com.marcusrosado.itadaki` and updates itself from this repo's releases.

## What it changes

- The app has its own name and icon, so it can't be mistaken for an official Mihon build.
- The library opens on automatic sections built from reading status, ahead of the manual categories: Reading (Caught up,
  Behind), Plan to read, Completed, On hold (On hold, Hiatus) and Dropped. A linked tracker's status decides the
  section. For a series on no tracker, your own category does when it is named like a section, such as Reading or On
  Hold, and read progress otherwise. Those categories get no tab of their own. A finished series read to the end is
  Completed even while a tracker says reading, and the app sets those trackers to completed when tracking updates are
  on.
- A series in Reading whose source goes on hiatus moves to On hold > Hiatus, and moves back when the source status
  changes again or a new chapter arrives. A series in Plan to read stays there.
- Mark as on hiatus, in a series' ⋮ menu or in the library's ⋮ after long-pressing covers, puts it in Hiatus
  whatever the source says. It leaves when a new chapter arrives. While it is there, its page says On hiatus in the
  status line. Every library update checks Hiatus entries, whatever the restrictions and category settings say.
- A series in Hiatus goes on hold on its trackers, from Reading or Plan to read, and gets its earlier status there back
  when it leaves, or leaves the library. A series you put on hold, dropped or completed yourself keeps that status, and
  picking a status for a tracker in the app takes the series out of Hiatus. With tracking updates off, only a hiatus you
  marked by hand goes to the trackers.
- Incognito mode shows one more section, Hidden. Series added to the library in incognito mode go there, and Hide and
  Unhide, in a series' ⋮ menu or after long-pressing covers in incognito mode, move existing ones. A hidden series is in
  no other section or category. Outside incognito mode it's also missing from search, Updates, History, Upcoming and the
  migration list, and it never shows in the widget or in library update notifications. Reading it saves its progress,
  but not its history, and doesn't update trackers. Its new chapters aren't downloaded automatically.
- Settings > Library > Library tabs orders the tabs. Every status and every category can go anywhere, such as a category
  before Reading, and the button on Reading and On hold swaps the two sections inside. It also picks the start tab, such
  as Reading > Behind, that the library opens on.
- The heart asks for a reading status first, above your own categories. The status goes to the series' trackers. A
  series on no tracker is looked up on the ones you're logged in to, and added there when exactly one result has its
  title. Otherwise the app keeps the status itself until you link a tracker, which then gets it, or until you read on.
  Long-press the heart to change it later. Series added in incognito mode go to Hidden and get no status.
- An extension's page has a switch, shown in incognito mode, that hides the extension outside it. It and its sources are
  then missing from Browse, the extension list, global search, migration and extension updates.
- While a series has downloads, the download menu on its page starts with an entry that deletes them all, queued ones
  included.
- A line in a series' chapter list marks how far its tracker says you've read, whichever scanlator's chapters are shown.
  The flag at the top scrolls to it.
- A series' page takes its colours from its cover, which fills the top of the page. The large button goes on with the
  next chapter, or says when one is expected once you've read them all. Read chapters at the old end of the list fold
  into one row, unless a filter is on.
- A card above the library's covers goes on with the series you last read, while it has something left to read. It
  scrolls away with the covers.
- Updates come in one card per day, with a series' new chapters in one row. The arrow lists them one by one. What you've
  read folds into one row at the end of its day, unless a filter is on.
- On phones the tab bar floats over the page. A cover you tap grows into its series' page and shrinks back when you
  leave.
- Covers show their titles below them unless you pick another display mode.
- Library updates run every 12 hours on any unmetered network by default, and skip only finished series.
- The library's update button checks the sections and categories you pick, whatever the restrictions say. Press and hold
  it to pick them. Caught up and Hiatus are picked to begin with.

## Keeping it in sync

The fork is a short stack of commits on top of upstream `main`. New code lives under `mihon/bandit/` in `app` and
`domain` and in the fork's resources, and upstream files carry only small hooks into it. Keep it that way: each new
feature as its own commits, touching as few upstream lines as it can. Upstream's composables for the series page's
header and chapter rows, the library's tabs and the updates list stay in place unused, so its changes to them don't
conflict.

`.github/workflows/bandit-sync.yml` runs every Monday, on demand and on every push to `main`. It rebases the fork onto
upstream `main` and force pushes the result. A clean rebase is built, signed and published as a release tagged
`v<upstream version>-bandit.<n>`, which the in-app updater installs. A conflict leaves `main` alone and opens an
issue that says how to resolve it.

Pull requests are built by `.github/workflows/bandit-build.yml`. Merge them with a rebase merge, so the stack keeps its
small commits. Upstream's own workflows are disabled in this repo's Actions settings.

## Setup

The sync workflow needs:

| Name | Kind | What |
| --- | --- | --- |
| `BANDIT_SIGNING_KEY` | secret | Release keystore, base64 |
| `BANDIT_KEYSTORE_PASSWORD` | secret | Keystore password |
| `BANDIT_KEY_ALIAS` | secret | Key alias |
| `BANDIT_KEY_PASSWORD` | secret | Key password |
| `BANDIT_SYNC_DEPLOY_KEY` | secret | Private half of a deploy key with write access, so the rebase can push upstream's workflow changes |
| `BANDIT_CERT_SHA256` | variable | SHA-256 of the signing certificate; releases signed with anything else are refused |

Every release must be signed with the same key, or updates stop installing over the app. Keep a copy of the keystore
somewhere safe outside the repo; GitHub can't hand a secret back.

## Moving from Mihon Bandit

Releases up to v0.21.3-bandit.8 were a separate app, Mihon Bandit (`app.mihon.bandit`). Android installs Itadaki next to
it, with an empty library. To move:

1. In Mihon Bandit, write down the series you marked as on hiatus yourself. Then create a backup in More > Data and
   storage, with sensitive settings included to stay logged in to trackers.
2. In Itadaki, pick the same storage folder, which keeps the downloads, and restore the backup.
3. Install or trust your extensions again.
4. Mark those series as on hiatus again. Until you do, their trackers go back to the status from before the hiatus.
5. Uninstall Mihon Bandit once your library looks right. Do it before logging in to a tracker, or the login can end up in
   the old app.

## Known limits

- Tracker logins use Mihon's redirect links, so with Mihon installed too, Android asks which app should finish the
  login. Pick Itadaki.
- Pictures saved since the app was renamed go to `Pictures/Itadaki`. Earlier ones stay in `Pictures/Mihon Bandit`.
- Release builds keep upstream's version code, since upstream's data migrations are keyed on it, and only the
  version name carries the fork's release number. Android installs an update with an equal version code.
- Outside incognito mode, a hidden series still says it's in the library when you find it in its source, counts in
  Statistics, can turn up as a duplicate when you add a similar title, and shows in the download queue and its
  notifications while one of its chapters downloads.
- Hiding an extension doesn't hide the series you added from it; hide those themselves.
- AniList allows few requests a minute, and going on hold takes two, so a library with many series in Hiatus needs a few
  minutes the first time. Anything that fails is tried again when the library opens or updates.
- The heart asks only while Settings > Library > Default category is Always ask. With a default category set, it adds
  the series there without asking.
- The fork's strings live in `app/src/main/res/values/strings_bandit.xml` rather than the i18n module, and its
  changes are listed here and in release notes rather than in `CHANGELOG.md`, so rebases don't conflict there.
