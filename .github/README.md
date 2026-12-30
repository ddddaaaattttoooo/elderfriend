<p align="center">
  <img src="../assets/banner.png" alt="Elderfriend" width="100%">
</p>

<p align="center">
  <a href="https://github.com/ddddaaaattttoooo/elderfriend/releases/latest"><img alt="Download Elderfriend on GitHub" src="https://img.shields.io/badge/Download-on%20GitHub-2f6f78?style=for-the-badge&logo=github&logoColor=white" /></a>
  <a href="https://ko-fi.com/ddddaaaattttoooo"><img src="https://img.shields.io/badge/Support-on%20Ko--fi-FF5E5B?style=for-the-badge&logo=kofi&logoColor=white" alt="Support Elderfriend on Ko-fi"></a>
  <a href="https://discord.gg/gr4uwUyYTG"><img alt="Join the Discord" src="https://img.shields.io/badge/Join-on%20Discord-5865F2?style=for-the-badge&logo=discord&logoColor=white" /></a>
</p>

> **New in 1.8.0:** a whole new look, from the home screen to setup and every menu. It can now be the phone and SMS app too, and it speaks 45 languages.

I made this for my great-grandmother. She's 87, and a normal phone is hard for her
to use. Elderfriend turns her home screen into one page of big buttons, with no
swiping, no tiny text and no hidden menus.

I made it for her first, and now I'm sharing it with everyone. Everyone deserves a smart
friend. It's free and works on Android 10 and newer.

<p align="center">
  <a href="https://cdn.jsdelivr.net/gh/ddddaaaattttoooo/elderfriend@main/docs/elderfriend.mp4"><img src="../docs/video.jpg" alt="Watch the Elderfriend video" width="80%"></a>
</p>

<p align="center">
  <img src="../docs/screenshots/setup.png" alt="Setup" width="19%">
  <img src="../docs/screenshots/home.png" alt="Home screen" width="19%">
  <img src="../docs/screenshots/favourites.png" alt="Favourites" width="19%">
  <img src="../docs/screenshots/caregiver.png" alt="Caregiver mode" width="19%">
  <img src="../docs/screenshots/calls.png" alt="Calls" width="19%">
</p>

<p align="center"><sub>Names and numbers in the screenshots are made up.</sub></p>

## What it does

The home screen has big buttons for Call, Contacts, Calls, Camera and Messages, and one button for each person who matters. It asks "Call Mary?" before it calls anyone, so a wrong tap is never a problem.

If she misses a call, the home screen says who it was and when, and one tap calls back.

Elderfriend can also be the phone app: big Answer and Hang up buttons, loud calls on speaker, and only contacts can ring if you want that.

It can be the SMS app too: big letters, a button that reads the message out loud, ready answers, and spam kept out of the way.

For emergencies there's an SOS button. Hold it for 3 seconds and it texts your location to one family member, then calls them. There's a 5-second countdown with a big CANCEL first.

It also:

- reads buttons, the time and the date out loud, if you turn that on
- has three text sizes
- warns when the battery is low
- can show other apps like WhatsApp or Viber
- speaks 45 languages, including English, ქართული, Русский, Español, Deutsch, العربية and हिन्दी. It follows the phone's language, or you pick one in setup

No account, no ads, no tracking.

## Install

1. Download the latest `Elderfriend-*.apk` from **Releases**.
2. Open it on the phone and allow the install.
3. Open **Elderfriend**.
4. Follow the four setup steps: permissions, buttons, apps and home screen.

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
| Contacts | show names and numbers, save new contacts |
| Phone | make calls, show signal |
| Call log | Calls list and missed-call reminder |
| Notifications | show incoming calls |
| Location | SOS only, asked only after an SOS number is set |
| SMS | SOS, and messages if you make Elderfriend the SMS app |

It has no internet permission, so it can't go online at all.

## Build

```bash
./gradlew assembleDebug
```

Needs JDK 17 and Android SDK 34. No libraries.

## License

[MIT](../LICENSE). Credits in [NOTICE](../NOTICE). Not affiliated with Google,
WhatsApp, Meta, Viber or Fossify.
