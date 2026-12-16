<p align="center"><img src="images/0-banner.png" alt="Daybrief: your personal secretary, on your phone"></p>

<p align="center"><a href="https://github.com/AnasPotter/daybrief/releases/latest"><b>⬇ Download Daybrief for Android</b></a></p>

<p align="center"><a href="https://rookieenough.github.io/Orion-Data/app/?id=daybrief"><img src="https://raw.githubusercontent.com/RookieEnough/Orion-Store/refs/heads/main/assets/orion-badge.png" alt="Get it on Orion Store" height="60"></a></p>

<table>
<tr><td width="33%"><img src="images/1-secretary.png" alt="Your personal secretary"></td><td width="33%"><img src="images/2-swipe.png" alt="Answer with a swipe"></td><td width="33%"><img src="images/3-reminders.png" alt="Reminders from your messages"></td></tr>
<tr><td width="33%"><img src="images/4-call-back.png" alt="Never forget to call back"></td><td width="33%"><img src="images/5-calendar.png" alt="Calendar and tasks"></td><td width="33%"><img src="images/6-edge-lighting.png" alt="Edge lighting"></td></tr>
<tr><td width="33%"><img src="images/7-things.png" alt="Things"></td><td width="33%"><img src="images/8-saved.png" alt="Saved"></td><td width="33%"><img src="images/9-widgets.png" alt="Widgets"></td></tr>
<tr><td width="33%"><img src="images/10-your-day.png" alt="Your day"></td><td width="33%"><img src="images/11-pick.png" alt="Pick what you need"></td><td width="33%"><img src="images/12-private.png" alt="Private"></td></tr>
</table>

# Daybrief

Your personal secretary, on your Android phone.

Daybrief reads your notifications and turns them into one short brief: the message that needs a reply, the call you should return, the reminder hiding in "meeting tomorrow at 10". Answer each one with a swipe, and see what's next on your calendar and task list.

**Everything stays on your phone.** No account, no ads, no tracking, no server.

## What it does

Pick only the parts you want. Each one can be switched off in Settings → Features, and a part that's off never asks for its permission.

- **Messages**: the messages that need you, as one question at a time: reply, remind me later, or done
- **Reminders and tasks**: reminders made from your messages, your tasks and your phone calendar together
- **People**: who to call back, keep in touch, birthdays
- **Things**: know when you last did anything (watering plants, car oil, vitamins)
- **Health**: sleep, steps and heart rate from your watch through Health Connect
- **Saved**: links you share and screenshots, and videos from TikTok, YouTube, Instagram and more, downloaded to your phone to watch offline
- **Edge lighting**: a glow on the screen edge for new messages
- **Your day**: morning summary, bedtime reminder, a lighter day after a short night, and a weekly look back

## Install

1. Open [Releases](https://github.com/AnasPotter/daybrief/releases/latest) on your phone and download **Daybrief.apk**.
2. Open it. Android asks to allow installing apps from your browser: allow it once.
3. Open Daybrief and pick what you want it to do.

Daybrief checks this page for new versions and offers to update itself (Settings → Backup & updates).

Needs Android 8 or newer on a 64-bit phone (almost every phone from the last few years). Made with Samsung Galaxy phones and One UI in mind, works on other Android phones too.

## Privacy

See [PRIVACY.md](PRIVACY.md). In short: your data never leaves your phone.

## Source code

Daybrief is open source under the [GNU GPL v3](LICENSE). You can read every line to see that your data stays on your phone.

To build it yourself you need JDK 17, the Android SDK (API 36) and Gradle 8.14 or newer:

```
gradle assemblePublicDebug
```

The APK is then in `app/build/outputs/apk/public/debug/`. Pull requests and bug reports are welcome.

## Support

Daybrief is free. If it helps you, you can [support it on Ko-fi](https://ko-fi.com/anaspotter) (PayPal, card or Google Pay).

Found a problem or have an idea? [Open an issue](https://github.com/AnasPotter/daybrief/issues).
