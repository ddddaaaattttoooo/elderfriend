<p align="center">
  <img src="../assets/banner.png" alt="Elderfriend — big buttons, one screen, nothing to get lost in" width="100%">
</p>

<p align="center">
  <a href="https://github.com/ddddaaaattttoooo/elderfriend/releases/latest"><img alt="Download Elderfriend on GitHub" src="https://img.shields.io/badge/Download-on%20GitHub-2f6f78?style=for-the-badge&logo=github&logoColor=white" /></a>
  <a href="https://ko-fi.com/ddddaaaattttoooo"><img src="https://img.shields.io/badge/Support-on%20Ko--fi-FF5E5B?style=for-the-badge&logo=kofi&logoColor=white" alt="Support Elderfriend on Ko-fi"></a>
  <a href="https://discord.gg/gr4uwUyYTG"><img alt="Join the Discord" src="https://img.shields.io/badge/Join-on%20Discord-5865F2?style=for-the-badge&logo=discord&logoColor=white" /></a>
</p>

Elderfriend is a simple Android home screen for an older parent or
grandparent. One screen of big buttons. No swiping, no small text, no hidden
menus.

I first made it for my 87-year-old great-grandmother, but every grandparent
deserves a phone that is easy to use. Android 10+, free, MIT.

<p align="center">
  <img src="../assets/elderfriend-ad.gif" alt="Elderfriend: big buttons, who called in words, hold SOS for help, family one tap away" width="720">
</p>

<p align="center">
  <img src="../docs/screenshots/home.png" alt="Home screen" width="23%">
  <img src="../docs/screenshots/favourites.png" alt="Favourites" width="23%">
  <img src="../docs/screenshots/caregiver.png" alt="Caregiver mode" width="23%">
  <img src="../docs/screenshots/calls.png" alt="Calls" width="23%">
</p>

<p align="center"><sub>Names and numbers in the screenshots are made up.</sub></p>

## What it does

- Big buttons for Call, Contacts, Calls, Camera and Messages.
- Favourites: one button per important person.
- SOS: hold it for 3 seconds. After a 5-second countdown (with a big CANCEL) it texts your location to one family member and calls them. A caregiver can send a test text from caregiver mode to check it works.
- "Mary called at 14:30 — call back" on the home screen. Missed calls are red in the Calls list.
- Warns when the battery is low.
- Asks "Call Mary?" before every call.
- Read aloud: says each button's name out loud, and the time and date when the clock is tapped (optional).
- Text size: normal, large or extra large.
- You choose which other apps get a button (WhatsApp, Viber and others).
- English, Русский, ქართული.
- No internet permission. No account, no ads, no tracking.

## Install

1. Download the latest `Elderfriend-*.apk` from **Releases**.
2. Open it on the phone and allow the install.
3. Press **Home**, choose **Elderfriend**, tap **Always**.
4. Allow Contacts, Phone and Call log.

More detail: [docs/INSTALL.md](../docs/INSTALL.md). Prefer a script?
`tools/setup.sh Elderfriend.apk`. Prefer an AI helper? [PROMPT.md](../PROMPT.md).

## Caregiver mode

Hold the clock for 3 seconds. Here you pick buttons, apps, favourites and the
SOS number. A normal tap does nothing, so it can't be opened by accident.

**Georgian voice for read aloud:** Google's voice has no Georgian. Install the free **RHVoice** app from Google Play, open it and download the Georgian voice (Natia). Elderfriend uses it by itself. Russian and English work with the voice the phone already has.

## Permissions

| Permission | Why |
|---|---|
| Contacts | show names and numbers |
| Phone | make calls, show signal |
| Call log | Calls list and missed-call reminder |
| Location, SMS | SOS only, asked only after an SOS number is set |

The app has **no internet permission**. It can't go online.

## Build

```bash
./gradlew assembleDebug
```

Needs JDK 17 and Android SDK 34. No libraries.

## License

[MIT](../LICENSE). Credits in [NOTICE](../NOTICE). Not affiliated with Google,
WhatsApp, Meta, Viber or Fossify.
