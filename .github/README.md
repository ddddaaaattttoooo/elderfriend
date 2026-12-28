<p align="center">
  <img src="../assets/banner.png" alt="Elderfriend" width="100%">
</p>

<p align="center">
  <a href="https://github.com/ddddaaaattttoooo/elderfriend/releases/latest"><img alt="Download Elderfriend on GitHub" src="https://img.shields.io/badge/Download-on%20GitHub-2f6f78?style=for-the-badge&logo=github&logoColor=white" /></a>
  <a href="https://ko-fi.com/ddddaaaattttoooo"><img src="https://img.shields.io/badge/Support-on%20Ko--fi-FF5E5B?style=for-the-badge&logo=kofi&logoColor=white" alt="Support Elderfriend on Ko-fi"></a>
  <a href="https://discord.gg/gr4uwUyYTG"><img alt="Join the Discord" src="https://img.shields.io/badge/Join-on%20Discord-5865F2?style=for-the-badge&logo=discord&logoColor=white" /></a>
</p>

I made this for my great-grandmother. She's 87, and normal phones are a pain for
her. So her home screen is one page of big buttons. No swiping, no tiny text,
no hidden menus.

Now anyone can use it. Everyone deserves a smart friend. Android 10+, free.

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

The home screen has big buttons for Call, Contacts, Calls, Camera and Messages, and one button for each person who matters. It asks "Call Mary?" before it calls anyone, so a wrong tap doesn't matter.

If she misses a call, the home screen says who it was and when, and one tap calls back.

For emergencies there's an SOS button. Hold it for 3 seconds and it texts your location to one family member, then calls them. There's a 5-second countdown with a big CANCEL first.

It also:

- reads buttons, the time and the date out loud, if you turn that on
- has three text sizes
- warns when the battery is low
- can show other apps like WhatsApp or Viber
- speaks English, Русский and ქართული

No account, no ads, no tracking.

## Install

1. Download the latest `Elderfriend-*.apk` from **Releases**.
2. Open it on the phone and allow the install.
3. Press **Home**, choose **Elderfriend**, tap **Always**.
4. Allow Contacts, Phone and Call log.

More detail: [docs/INSTALL.md](../docs/INSTALL.md). Prefer a script?
`tools/setup.sh Elderfriend.apk`. Prefer an AI helper? [PROMPT.md](../PROMPT.md).

## Caregiver mode

Hold the clock for 3 seconds to pick the buttons, apps, favourites and SOS number.
You can send a test SOS text from here too. A normal tap does nothing, so
nobody opens it by accident.

Georgian read aloud needs one extra app, because Google's voice doesn't speak
Georgian. Install the free RHVoice from Google Play and download the Natia
voice. Elderfriend finds it by itself.

## Permissions

| Permission | Why |
|---|---|
| Contacts | show names and numbers |
| Phone | make calls, show signal |
| Call log | Calls list and missed-call reminder |
| Location, SMS | SOS only, asked only after an SOS number is set |

It has no internet permission, so it can't go online at all.

## Build

```bash
./gradlew assembleDebug
```

Needs JDK 17 and Android SDK 34. No libraries.

## License

[MIT](../LICENSE). Credits in [NOTICE](../NOTICE). Not affiliated with Google,
WhatsApp, Meta, Viber or Fossify.
