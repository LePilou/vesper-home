<!-- fork Pilou -->
## Fork de Pilou (Wholphin, Jellyfin, Seerr)

Ce dépôt est un fork de Vesper Home 1.7.2 (licence MIT) pour la TV de Pilou. Différences avec l'original :

- **Lecteur : Wholphin** (client Jellyfin pour Android TV). « Lire » ouvre le titre dans Wholphin (directement
  s'il est dans la bibliothèque Jellyfin, sinon par la recherche de Wholphin). « Continuer à regarder » lit
  d'abord ce que Wholphin publie.
- **Jellyfin** : connexion au serveur depuis la TV (ou la page téléphone), badge « dans Jellyfin » sur les fiches,
  « Épisodes suivants » et « Récemment ajoutés » comme faces de la rangée Ma liste.
- **Seerr** (Jellyseerr/Overseerr) : statut et bouton « Demander » sur les fiches (saisons, serveur Sonarr/Radarr).
- **Retirés** : Nuvio, Stremio et les add-ons Stremio, le guide TV en direct (Live TV, playlists M3U/XMLTV,
  `livetv-addon/`), le programme de mise à jour intégré (il proposerait les versions officielles).
- Les fiches films/séries restent alimentées par **TMDB** (clé gratuite, saisie sur la TV).

**Build** (Java pur, sans Gradle), depuis la racine du dépôt :

```sh
JAVA_HOME=/opt/android/jdk-21 ANDROID_HOME=/opt/android/sdk BUILD_TOOLS=37.0.0 ./launcher/check.sh
```

APK signé : `launcher/build/VesperHome.apk`. **Clé** : `keystore/pilou-release.jks` (hors Git, à sauvegarder ;
sans elle, impossible d'installer une mise à jour par-dessus). Version `1.7.2-pilou.N`, détails dans
[CHANGELOG.md](CHANGELOG.md). La suite de ce README est celle de l'original, en anglais : les passages sur
Nuvio, Stremio, les add-ons et Live TV ne s'appliquent pas à ce fork.

---

<div align="center">

<img src="screenshots/v6-spotlight.webp" alt="The Spotlight fills Home with film artwork above a small dock of apps" width="100%">

<br>

# Vesper Home

A calm, cinematic home screen for Android TV.<br>
Full-screen film art, a small dock for your own apps, and nothing sponsored.<br>
No Vesper account, no ads, no tracking.

<br>

[**Download Vesper Home**](https://github.com/KC900/vesper-home/releases/latest) &nbsp;·&nbsp; Downloader&nbsp;**4975548**

<sub>[Watch a minute of Vesper](https://raw.githubusercontent.com/KC900/vesper-home/main/screenshots/vesper-1.6.0.mp4) (15 MB) &nbsp;·&nbsp; [Set up your TV](#install) &nbsp;·&nbsp; [What’s new](CHANGELOG.md)</sub>

</div>

<br>

Vesper is an independent launcher for Android TV 8+, Google TV and NVIDIA Shield. Pin the apps you already use. Browse films here and open them in [Nuvio](https://nuvio.tv) or Stremio with your own sources.

Vesper follows your TV’s language: English, Dutch, French, German, Italian, Spanish, Portuguese or Polish.

You’ll need a free [TMDB API key](https://www.themoviedb.org/settings/api) for the film artwork and details.

[Make it yours](#make-it-yours) &nbsp;·&nbsp; [Movie night](#movie-night) &nbsp;·&nbsp; [TV controls](#apps-and-tv-controls) &nbsp;·&nbsp; [Privacy](docs/help-and-privacy.md#privacy)

<br>

<p align="center">
  <img src="screenshots/v6-browse.jpg" alt="The focus ring rests on Dune: Part Two at the end of the Watchlist. The film fills the background." width="100%">
  <br>
  <b>Browse, and the whole screen follows.</b><br>
  <sub>Press Down from the dock. Pause on Dune: Part Two and its artwork fills the screen.</sub>
</p>

<br>

<p align="center">
  <img src="screenshots/v6-details.jpg" alt="Details for Dune: Part Two, with its cast, More from Dune and More like this" width="100%">
  <br>
  <b>From one film to the next.</b><br>
  <sub>Watch the trailer, follow an actor into another film or find the rest of the collection.</sub>
</p>

<br>

<a id="install"></a>
## Set up your TV

For Android TV 8 or later, including Google TV and NVIDIA Shield. You can try Vesper as an app before changing what the Home button does.

<a id="on-the-tv-recommended"></a>

1. On your TV, enter **`4975548`** in **Downloader by AFTVnews** and install (or download `VesperHome.apk` from [the latest release](https://github.com/KC900/vesper-home/releases/latest)).
2. Open **Vesper Home** and choose **Open setup checklist**. Add a free [TMDB API key](https://www.themoviedb.org/settings/api) by scanning the QR code with a phone on the same Wi-Fi — or press **Type TMDB key on TV**, or [set up from a computer](docs/help-and-privacy.md#install-from-a-computer).
3. Choose whether to set Vesper as your **Default home app**, switch on **Vesper Home button** in Accessibility, and allow **Continue watching access**. You can return to the checklist any time under **Settings → Apps & sources → Setup checklist**.

**Google TV** (Android 13+) may need a computer once to allow the Home button (*restricted setting*). On **stock Fire TV**, open Vesper as an app from **Your Apps & Channels** — the Home button still opens Amazon’s screen. [Device help and recovery](docs/help-and-privacy.md#troubleshooting)

**Going back?** On Google TV or Android TV with Google’s launcher, start with **Settings → Device & storage → Uninstall Vesper**. On stock Fire TV, remove Vesper from the TV’s app settings.

<a id="what-works-on-each-tv"></a>
<details>
<summary><b>What works on each TV</b></summary>

<br>

| | Android TV and Shield | Google TV | Fire TV |
|---|---|---|---|
| Home, Search, profiles, Settings | Yes | Yes | Yes, opened as an app |
| Vesper’s menus in your language | Yes | Yes | Yes |
| The Home button opens Vesper | Yes | Yes (Android 13+ may need a computer once) | No: Amazon keeps the Home button |
| Remote buttons with a job | Yes | Yes | Not from the TV’s settings (see below) |
| Ambient as the TV’s own screensaver | Yes: pick **Vesper Ambient** in the TV’s screensaver settings | Yes: **Use Vesper’s Ambient** (needs network debugging or a computer) | No: Amazon’s Ambient Experience shows its own. Ambient still comes on over Vesper’s Home |

**Fire TV, for advanced users:** Fire TV’s Accessibility settings don’t list Vesper’s **Home button** service, but a computer with ADB can switch it on. **Remote buttons** then work; the Home button still opens Amazon’s home screen. Seen working on a Fire TV Stick 4K with Fire OS 8. Amazon doesn’t offer this, so a Fire OS update may switch it off again.

Look first, and write both answers down. These lines change nothing:

```bash
adb shell settings get secure enabled_accessibility_services
adb shell settings get secure accessibility_enabled
```

**Does the first answer name a service,** such as a screen reader? Skip the next block: it would switch that service off. Keep it in front of Vesper’s, with a colon between them: `adb shell settings put secure enabled_accessibility_services FIRST_ANSWER:com.vesper.home/com.vesper.home.HomeButtonService`, then `adb shell settings put secure accessibility_enabled 1`.

**Only if the first answer is `null` or empty:**

```bash
adb shell settings put secure enabled_accessibility_services com.vesper.home/com.vesper.home.HomeButtonService
adb shell settings put secure accessibility_enabled 1
```

**To undo,** put both answers back with the same two `put` lines, `enabled_accessibility_services` first. For an answer that was `null` or empty, use `adb shell settings delete secure` and the setting’s name instead.

</details>

<a id="what-you-get"></a>
## Make it yours

Each person can choose a backdrop and come back to their own shows.

To open the phone page, go to **Settings → Apps & sources → Phone setup (QR)** on the TV. Scan the code with a phone on the same Wi-Fi.

<details>
<summary><b>Set up profiles for the family</b></summary>

Add people under **Settings → Profiles**. Choose an initial, one of 24 avatars or a photo from your phone. Switch from the avatar beside Search, or turn on **Ask who’s watching on wake**.

Each person gets their own Watchlist, For you picks, Continue watching, theme and content language. Switching Vesper profiles leaves the profile inside your player app alone.

<p align="center">
  <img src="screenshots/v5-profiles.png" alt="Who's watching? profile picker on Vesper Home" width="100%">
</p>

</details>

<details>
<summary><b>Layouts, themes and wallpapers</b></summary>

- **Cinema Dock or Classic.** Turn off **Settings → Layout & weather → Cinema Dock layout** for Classic rows. You can put apps first, show titles and years on posters, or adjust the screen margins if your TV cuts off the edges.
- **Colour and motion.** Pick one of eight glass themes in **Look & theme**. Let **Layout & weather → Colours from artwork** tint the glass as you browse. **Reduced motion** in Look & theme stops the drifting background, zoom and gliding focus ring.
- **Your pictures.** Upload up to 20 wallpapers from your phone. Each profile can choose **Look & theme → Backdrop → Your wallpapers**. The pictures are shared across the TV.
- **Icons.** Select an **Icon pack** under **Apps & sources** or upload individual icons from your phone, even for All apps and Settings.

[More ways to personalise Home](docs/features.md#look-and-feel)

</details>

## Movie night

Pick up last night’s episode or follow a familiar face from one film to the next. After sunset, Evening mode warms the colours and dims the artwork. The sleep timer can even leave a few minutes for the credits.

<details>
<summary><b>Search by voice or browse 22 services</b></summary>

Can’t remember the title? Say an actor’s name in **Search** or type it. Open their filmography and pick a poster. Search also finds directors, films, series and installed apps.

- **Streaming services** lets you browse 22 catalogues. Rows such as Top 10 and new releases vary by service and region. Hold **OK** on a service to pin it to the front or hide it.
- **Details** can show a trailer, an age rating, when a film comes home or when the next episode airs. Films in a collection appear together before similar titles.

Vesper helps you find the film. You bring your own player, sources and subscriptions.

</details>

<details>
<summary><b>Tune Spotlight, language and region</b></summary>

In **Settings → Spotlight & For you**, pick films, series or both, set a minimum rating and choose how often titles change. **Change title every** rotates the current selection while **More info** has focus. **New titles every** brings in a fresh selection at set times: every 6 hours means 0:00, 6:00, 12:00 and 18:00.

- **Content language** follows your profile and changes TMDB titles and descriptions where available.
- **Vesper’s own menus** follow the TV’s language: English, Dutch, French, German, Italian, Spanish, Portuguese (Brazil) or Polish. Translated with AI and checked by two independent AI reviews; if something reads wrong, [say so](https://github.com/KC900/vesper-home/issues).
- **Layout & weather → Content region** is shared by the TV. It shapes local releases and service catalogues. **New at home** highlights films recently released to stream, rent or buy in your region.

</details>

<details>
<summary><b>Continue watching and For you</b></summary>

**Continue watching** shows progress or time left when an app shares it through Android TV’s Watch Next. Select a card to return to the app it came from. Hold **OK** to hide a title or, with profiles on, move it to someone else or **Show for everyone**.

**For you** uses what you save and watch to put together recommendations on your TV. Hold **OK** on a suggestion and choose **Not interested**. Under **Settings → Spotlight & For you**, you can mix these picks into Spotlight or turn them off.

**Settings → Apps & sources** lets you bring back hidden titles, turn **Fill in from other apps** on or off, and choose under **Apps that fill in** which apps may add their titles.

</details>

<details>
<summary><b>Choose a player for just one film</b></summary>

Set your usual player under **Settings → Apps & sources → Player app**. For one title, hold **OK** on the play button in Details to open **Open with…** without changing your default.

*Fork Pilou:* the player is always Wholphin, which opens titles from your Jellyfin library directly and shares its progress with Continue watching. You can pin Plex or Kodi as apps, but Vesper doesn’t browse their libraries.

</details>

<details>
<summary><b>Evening mode, Ambient and sleep timer</b></summary>

- **At startup**, a star crosses the sky before Home appears. Skip it with **OK** or turn off **Welcome animation** in **Layout & weather**.
- **After sunset**, Evening mode warms and dims the artwork. In **Look & theme → Atmosphere**, try Cinema Night or let Live Weather bring rain or snow to Home. Set your city under **Layout & weather → Weather location**.
- **When Home goes quiet**, the controls can fade away. Set **Device & storage → Ambient mode after**. Under **Layout & weather**, choose whether to show the clock and let **Art-Frame backdrop rotation** change film stills or your own wallpapers every minute. Like a film you see? Press **OK** and its page opens.
- **Over any app,** Ambient can be the TV’s own screensaver: **Settings → Device & storage → TV screensaver**. A Fire TV with Amazon’s Ambient Experience keeps Amazon’s.
- **Sleep timer** at the bottom of Settings offers 30, 60 or 90 minutes. If Continue watching knows how much is left, you can also set a timer for that estimate plus three minutes. The timer on Home lets you add time or cancel. Putting the device to sleep requires Network debugging.

</details>

## Apps and TV controls

Keep your favourite apps in the dock and leave the rest in All apps. Depending on your TV, you can also switch HDMI inputs, free up space or block ads and trackers with NextDNS.

<details>
<summary><b>Pin, group or hide your apps</b></summary>

In **All apps**, hold **OK** on your sports, music or VPN app to **Pin to Cinema Dock**. The dock holds up to ten apps. Hold **OK** on a dock icon to move it left or right.

Group apps under Watch, Play, Listen or Tools in All apps. To bring back an app you hid, choose **Settings → Apps & sources → Show hidden apps again**.

</details>

<details>
<summary><b>Remote buttons, the Shield remote and HDMI inputs</b></summary>

Give a spare button on your remote a job under **Settings → Device & storage → Remote buttons**: an app, **All apps**, Vesper’s settings, or nothing at all. Home, Back, the arrows, OK, volume, mute and power keep theirs. It uses the **Vesper Home button** service, so switch that on first. On a Fire TV, see [What works on each TV](#what-works-on-each-tv).

On the Shield, enable **Vesper Home button** in Accessibility. Press Home once for Vesper, twice for recent apps or hold it for All apps. The service never reads the screen.

The Shield’s Netflix button can get a job too, and Netflix stays on. Or turn on **Disable Netflix button** in Settings → Device & storage, which **also disables the Netflix app**. Switch it off to bring the app back.

On TVs that expose HDMI inputs to Android, look for **HDMI** at the top of Home. If the TV reports several ports, you can pick one. Availability and switching depend on the TV. Don’t need it? Hide it with **Layout & weather → HDMI button**.

</details>

<details>
<summary><b>Block ads and trackers with NextDNS</b></summary>

On TVs with **Network debugging**, Vesper can use your NextDNS profile to filter DNS requests across the TV. What gets blocked depends on your profile.

1. Find your profile ID in your NextDNS account. On the phone page, open **Advanced (NextDNS)**, enter it under **NextDNS Profile ID** and choose **Save settings**.
2. On the TV, turn on **Settings → Device & storage → Ad & tracker blocking** and confirm. Use the same switch to turn it off.

Wireless debugging alone won’t work for this setting. [Device requirements](docs/features.md#nvidia-shield-controls) · [Privacy](docs/help-and-privacy.md#privacy)

</details>

<details>
<summary><b>Free up storage and find settings</b></summary>

Use **Search settings** at the top of Settings. Say or type a setting’s name and press **OK** to jump to it. The TV’s own settings are one press away at the foot of Settings’ left column.

- Under **Device & storage**, check free space or choose **Show biggest apps**. With **Network debugging**, you can clear app caches, change animation speed and, on supported devices, turn off **Google TV recommendations**.
- Finished setting up? Turn on **Hide setup checklist** at the bottom of the checklist. Next time you open Settings it stays out of the menu. Find it again under **Apps & sources → Setup checklist**.

[Device help](docs/help-and-privacy.md#troubleshooting) · [Mac and Windows tools](docs/build-and-tools.md#mac-toolkit)

</details>

<details>
<summary><b>Back up or move to another TV</b></summary>

On the phone page, open **Backup & Restore** and choose **Download backup**. On the other TV, scan its setup code and choose **Restore from file** on your phone.

The file includes profiles, Watchlists and avatar photos. Keys and private links are excluded by default. If you include them, set a passphrase to protect them. Wallpapers stay on the original TV.

[What travels with your profile](docs/features.md#profiles-and-backups-optional)

</details>

<a id="updating"></a>
<details>
<summary><b>How do I update or go back?</b></summary>

<br>

- **From v1.6.0 onwards**, with **Check for updates** on, Vesper checks at most once a day. Home offers each new version once. Choose **Install now** (Android asks you to confirm installation), or come back to it in Settings.
- **Manual updates from v1.4.0 onwards:** **Settings → Backup & updates → About & updates → Install now**.
- **On v1.3.3:** **Settings → Device & Live TV → About → Install now**.
- **Earlier versions:** enter **`4975548`** in Downloader. Your settings stay either way.
- **Going back:** on Google TV or Android TV with Google’s launcher, start with **Settings → Device & storage → Uninstall Vesper**. On stock Fire TV or other TVs, see [full update and recovery instructions](docs/help-and-privacy.md#updating-and-going-back).

</details>

<br>

<p align="center">
  <img src="screenshots/v6-ambient-godfather.jpg" alt="In Ambient mode, the controls fade away. The Godfather fills the screen, with the time and weather in the corner." width="100%">
  <br>
  <b>Leave the remote on the sofa.</b><br>
  <sub>With Ambient on, the controls fade away. The picture stays, with the time and weather.</sub>
</p>

<br>

---

<p align="center">
  <a href="docs/features.md">Features</a> &nbsp;·&nbsp;
  <a id="more-to-see"></a><a href="docs/features.md#more-screens">More screens</a> &nbsp;·&nbsp;
  <a id="privacy"></a><a href="docs/help-and-privacy.md#privacy">Privacy</a> &nbsp;·&nbsp;
  <a id="troubleshooting"></a><a href="docs/help-and-privacy.md#troubleshooting">Troubleshooting</a><br>
  <a id="mac-toolkit"></a><a href="docs/build-and-tools.md#mac-toolkit">Mac &amp; Windows tools</a> &nbsp;·&nbsp;
  <a id="build-and-test"></a><a href="docs/build-and-tools.md#build-and-test">Build &amp; test</a> &nbsp;·&nbsp;
  <a href="CHANGELOG.md">Changelog</a> &nbsp;·&nbsp;
  <a id="credits-and-licence"></a><a href="docs/help-and-privacy.md#credits-and-licence">Credits</a> &nbsp;·&nbsp;
  <a href="LICENSE">MIT licence</a>
</p>

<p align="center">
  <sub>Vesper started as a fork of <a href="https://github.com/jyotiprakash101/horizon-home-kit">Horizon Home Kit</a>. This product uses the <a href="https://www.themoviedb.org">TMDB</a> API but is not endorsed or certified by TMDB. Vesper hosts no video: it shows metadata from keys you provide and opens apps already on your TV.</sub>
</p>
