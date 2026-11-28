# Rosso Remote

An Android app that turns your phone into a remote for a Rosso smart TV over
Wi‑Fi. It works with two kinds of TV:

- **Vestel-made Smart TVs** (sold as Rosso, Toshiba, JVC, Hitachi, Telefunken,
  Finlux and others), which take "virtual remote" commands on port 56789. Turn
  on **Virtual Remote** in the TV's settings for these.
- **Android TV / Google TV**, using the same protocol as Google's TV remote.

For TVs with Bluetooth, **Add Bluetooth** (in the TV list, and offered
automatically when Wi‑Fi alone can't do every button) makes the phone a
Bluetooth keyboard and media remote: pair the TV with the phone from the TV's
Bluetooth settings once (Android 9+). After that the app keeps Wi‑Fi and
Bluetooth connected together while it's open, reconnects Bluetooth by itself if
it drops, and sends each button over whichever link can do it: buttons and
typing over Bluetooth, YouTube/Netflix over Wi‑Fi. The line under the status
shows both links.

Other Linux smart TVs that only offer YouTube/Netflix casting (DIAL) and a
media renderer (DLNA) get a limited remote: volume and mute, opening YouTube
and Netflix, and closing them with Home or Back.

**Download:** [rosso-remote.apk](https://github.com/icmrnbw/tv-remote/releases/latest/download/rosso-remote.apk)
(Android 8.0 or newer). Open the file on your phone and allow installing from
your browser or file manager when Android asks.

## Using it

1. Make sure the phone and the TV are on the same Wi‑Fi network.
2. Open Rosso Remote. It searches the Wi‑Fi for TVs (by name and by scanning
   the network) and says what kind of TV each one is; tap yours. If it isn't listed, tap
   **Enter IP address** and type the address shown on the TV under
   Settings → Network & Internet.
3. Android TV only: the TV shows a 6 character code. Type it into the app and
   tap **Pair**. You only do this once.

If a Vestel-made TV ignores the buttons, look in its settings (often
Settings → System → More, or Network) for **Virtual Remote** and turn it on.

The remote has power, input, mute, settings, the arrow pad with OK, back, home,
menu, volume and channel (hold to repeat), play/pause, rewind/fast forward, a
number pad, and shortcuts to YouTube, Netflix, Prime Video and Disney+.

### TV info

The **ⓘ** button next to **TV** shows what the TV reports about itself over
Wi‑Fi (name, maker, model, firmware, system), with a Copy button, plus how
to check by hand whether it has Bluetooth. TVs don't report Bluetooth over
Wi‑Fi, so the manual check is the reliable one.

### Voice typing

Open a search box on the TV (for example in YouTube), tap **🎤 Speak** and say
what you're looking for. The phone's speech recognition turns it into text and
the app types it on the TV. **⌨ Type** does the same with the phone keyboard.

- Android TV / Google TV: the text goes straight into the focused text field
  (like Google's TV remote app does); if the TV hasn't reported one, the app
  presses the keys one by one.
- Bluetooth mode: the phone types it as a Bluetooth keyboard (US layout, so
  English letters, digits and symbols only).
- Vestel and DIAL/DLNA-only TVs have no way to receive text over Wi‑Fi.

## How it works

On Android TV the app speaks the same protocol as Google's own TV remote
("Android TV Remote Service", ports 6466 and 6467). Pairing exchanges
certificates; the code on the TV proves both sides are talking to each other.

On Vestel TVs each button is an HTTP POST of
`<remote><key code='1012'/></remote>` to `http://TV:56789/apps/SmartCenter`,
and YouTube / Netflix start through DIAL (`POST /apps/YouTube`).

For any other TV, the TV list's **Check this TV** report shows what the TV
runs, which is the starting point for adding support.

## Building

GitHub Actions builds the APK on every push to `main` and publishes it as a
release. To build locally with the Android SDK installed:

    ./gradlew assembleRelease

The APK is signed with `app/remote.keystore` so new versions install as
updates over old ones. `tools/` has a protocol test against a simulated TV.
