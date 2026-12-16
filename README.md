<p align="center">
  <img src="assets/logo.svg" width="128" alt="Gerät logo: a small radio-style unit with a terminal screen, speaker grille and two status lamps">
</p>

<h1 align="center">Gerät</h1>

<p align="center">A native Linux desktop client for <a href="https://novelai.net">NovelAI</a>, built for Bazzite (works on any modern x86-64 Linux).<br>One file, nothing to install alongside it.</p>

<p align="center">
  <img src="assets/goose-idle.svg" width="72" alt="GOOSE.SYS idle">
  <img src="assets/goose-work.svg" width="72" alt="GOOSE.SYS working">
  <img src="assets/goose-error.svg" width="72" alt="GOOSE.SYS error">
  <img src="assets/goose-done.svg" width="72" alt="GOOSE.SYS done"><br>
  <sub>Meet <b>GOOSE.SYS</b>, the mascot: idle, working, error, done.</sub>
</p>

*Gerät* (German: "device, apparatus") was previously called **NovelAI Desktop**. The logo is the unit itself: a little radio with a phosphor screen, a speaker grille and two status lamps that double as the umlaut.

> Unofficial. Not affiliated with Anlatan / NovelAI. You need your own NovelAI subscription.

## Features

**Images (F1)**
- Every NovelAI image model from V3 to V5, including character prompts (V4+)
- Live preview: watch each step as the image forms
- Anlas cost shown on the Generate button before you click, and the actual amount afterwards
- Opus free-generation guard (caps size and steps so Opus generations stay free)
- img2img: use any generated image (or a file) as a base, with Strength and Noise
- Tag suggestions as you type, as on NovelAI's site (↑/↓, Tab/Enter, Esc)
- Batches grouped in history, zoomable viewer (scroll to zoom, drag to pan, double-click for 100%)
- Everything auto-saved to `~/Pictures/NovelAI`

**Story (F2)**: the AI continues your text, with Memory, Author's Note, stop sequences, Retry/Undo and save/open.

**Chat (F3)**: chat with NovelAI's text models, with a system prompt and Regenerate.

**Stitch (F4)**: join images vertically or side by side. Pixels are copied 1:1 and the export is lossless PNG. Upload the result to DeviantArt.

**Story start page**: a new story opens on *Let's start writing!*. Set a genre and tags, then choose **Storyteller** (write alongside the AI) or **Text Adventure** (type Do / Say / Story actions). Or pick one of the built-in scenarios, or import a NovelAI `.scenario` file. Your own stories can be saved as scenarios too: on desktop they go in `~/.config/geraet/scenarios`.

**3D (F5)**: AI 3D models through [Meshy](https://www.meshy.ai): image → 3D (right-click any image → *Make 3D model*), several views → 3D, or text → 3D. Then retexture, remesh/convert, rig a character, and animate it from Meshy's animation library or from a typed description of a motion. The built-in viewer spins, zooms and plays animations. Models are saved to `~/Pictures/NovelAI/3D` as GLB plus any of FBX, OBJ, USDZ, STL, 3MF or Blend. See [Meshy](#meshy-3d).

**DeviantArt**: upload to Sta.sh or publish to your gallery through DeviantArt's official API, with DeviantArt's own tag suggestions as you type. Uploads are always labelled as AI-generated, with the NoAI opt-out on by default.

**References**: NovelAI's Precise Reference (keep a character and/or style) and Vibe Transfer, with the extra Anlas shown before you generate. V4.5 only for now.

**Local engine + LoRAs**: run your own checkpoints with any LoRAs from Civitai through ComfyUI, PixAI-style, on your own GPU. Browse and download LoRAs from inside the app. See [Local engine](#local-engine-comfyui).

**Look**: retro phosphor-green or amber terminal themes (with scanlines, a boot screen and CRT static between batch images), modern dark / light, or Frutiger Aero, Frutiger Metro, Soviet and Vaporwave (the goose gets an outfit for each). GOOSE.SYS lives in the status bar and reacts to what's going on.

## Install

1. Download `Geraet` from the [latest release](../../releases/latest).
2. Make it runnable and start it:
   ```bash
   chmod +x ~/Downloads/Geraet && ~/Downloads/Geraet
   ```
3. It offers to install itself into your app menu. Click **Install & restart**.

It lives in `~/.local/share/geraet/` and appears in the menu as **Gerät**. To remove it, run `~/.local/share/geraet/Geraet --uninstall`. Your settings stay in `~/.config/geraet/` until you delete them.

## Meshy (3D)

1. Meshy's API needs a **Pro plan or higher**. On [meshy.ai](https://www.meshy.ai), open your avatar → **API** → **Create API key**.
2. Paste it into Gerät under **Settings → Meshy** (*Check key* shows your credits).
3. On the **3D** tab, pick what to make. The credit cost shows next to the button before you start.

Good to know:
- Meshy deletes its copies of a model after **3 days**. Gerät downloads every finished model straight away, so your library keeps it. Retexture, remesh and rig chain from Meshy's copy while it exists; after that, Gerät uploads the GLB again. Animating needs a rig made in the last 3 days.
- Tasks keep running on Meshy if you close Gerät. Unfinished ones are picked up again the next time it starts.
- For rigging, generate in **A-pose** or **T-pose** (the *Pose* option) for the best results. Text → motion works on humanoid (biped) rigs.
- Android keeps models inside the app (*Save a copy* puts one in Download/Gerät). On iPad they're in Files → Gerät → NovelAI → 3D.

## Local engine (ComfyUI)

NovelAI can't load third-party LoRAs, so Gerät can also drive [ComfyUI](https://github.com/comfyanonymous/ComfyUI) on your own PC. It needs a graphics card with roughly 8 GB of VRAM or more for SDXL-class models (Illustrious, NoobAI, Pony).

One-time setup on Bazzite (everything lives in your home folder):

```bash
git clone https://github.com/comfyanonymous/ComfyUI ~/ComfyUI
cd ~/ComfyUI && python3 -m venv venv && source venv/bin/activate
# install PyTorch for your GPU (NVIDIA or AMD): copy the pip command from ComfyUI's README
pip install -r requirements.txt
```

1. Put a checkpoint (`.safetensors`) in `~/ComfyUI/models/checkpoints`. Illustrious- or NoobAI-based models suit anime LoRAs.
2. Start it: `cd ~/ComfyUI && source venv/bin/activate && python main.py --listen --preview-method auto`. `--listen` lets your phone connect; `--preview-method auto` gives live previews.
3. In Gerät: Settings → **Local engine**: tick *Use the local engine*, leave the address as `http://127.0.0.1:8188`, set **LoRA folder** to `~/ComfyUI/models/loras`, press **Test**.
4. Pick a **Local · …** model in the Images tab. The LoRAs box appears: **Browse Civitai…** to find and download LoRAs (some need a free Civitai API key in Settings), then set each one's weight. **+tags** adds its trigger words.

On Android, use your PC's network address instead (for example `http://192.168.1.20:8188`; on Bazzite, `ip -4 addr` shows it). Both devices must be on the same network.

## iPad

Gerät runs on iPad (iPadOS 16 or newer) with everything the Android app has, in the two-pane layout. Apple only lets apps from outside the App Store run if they're signed, so it installs through [SideStore](https://sidestore.io), which signs it with your own Apple ID:

1. Set up SideStore once by following its guide. This needs a computer for the first install only.
2. Get `Geraet.ipa` from the [latest release](../../releases/latest) onto the iPad: download it in Safari (signed in to GitHub), or send it from the PC with KDE Connect or AirDrop.
3. In SideStore, open **My Apps**, tap **+** and choose `Geraet.ipa`.
4. Open Gerät and paste your NovelAI token in Settings.

Apps signed with a free Apple ID stop opening after 7 days. Open SideStore and tap **Refresh All** before then (it can also refresh in the background). A free Apple ID allows 3 sideloaded apps at a time, SideStore included.

Updates: Settings → Updates downloads the new `Geraet.ipa` and opens the share sheet; pick SideStore to install it over the old one. Your settings stay.

Images are saved to Photos and to Files → On My iPad → Gerät → NovelAI. For the local engine, enter your PC's address (ComfyUI started with `--listen`) and allow local network access when asked.

## Android

Gerät also runs on Android phones and tablets (Android 10 or newer) with the same features. Phones get one scrolling page per tab with the Generate button pinned at the bottom; tablets get the two-pane desktop layout.

1. On the phone, download `Geraet.apk` from the [latest release](../../releases/latest) and open it. Android asks once to allow installs from your browser.
2. Paste your NovelAI token in Settings.
3. For updates: Settings → Updates takes the same repo and read-only token as the desktop app. It checks on launch and installs new versions after you confirm.

Images save to Pictures/NovelAI. Tap an image to view it full screen and pinch to zoom.

**DeviantArt on Android**: register the redirect URI shown in Settings → DeviantArt on your DeviantArt app (the same `http://localhost:8457/callback` as the desktop works), paste the client_id, and press Link account. The browser opens, you approve, then switch back to Gerät.

**Signing** (for maintainers): release APKs are signed with a key stored in the repo secrets `GERAET_KEYSTORE_B64` (base64 of the keystore) and `GERAET_KEYSTORE_PASSWORD`. Keep a backup of the keystore: Android only installs updates signed with the same key. Without the secrets, releases skip the APK; once they're added, run the Release workflow and it attaches the APK to the current release.

## Updates

Gerät updates itself. Each new version is published here as a release, and the app offers **Download, install & restart** on launch (or use Help → Check for updates). Downloads are checked against their `.sha256` before installing.

Because this repo is private, the app needs a read-only token to see the releases:

1. GitHub → Settings → Developer settings → **Fine-grained tokens** → Generate new token
2. Repository access: **Only select repositories** → `Gert`
3. Permissions: **Contents → Read-only** (nothing else)
4. In Gerät: Settings → General → **GitHub releases** = `TheQuartzite/Gert`, then paste the token into **GitHub token**

Without that, it still finds new versions you download into `~/Downloads`.

Help → What's new shows the changes. The version is always in the window title and status bar.

## Setup notes

- **NovelAI token**: novelai.net → User Settings → Account → *Get Persistent API Token* (starts with `pst-`). Paste it into Settings.
- **DeviantArt**: register a free app at [deviantart.com/developers/apps](https://www.deviantart.com/developers/apps) with client type **Public** and add the redirect URI shown in Settings → DeviantArt (default `http://localhost:8457/callback`) to its whitelist. Then paste the `client_id` into Settings and click **Link account**. The link lasts three months.

All tokens are stored only on your machine, in `~/.config/geraet/config.json` (mode 600).

## Building from source

```bash
pip install pyside6-essentials pyinstaller certifi
./build.sh            # → dist/Geraet and dist/Geraet.sha256
```

Or run it directly with `python3 geraet.py` (needs PySide6). The bundled fonts are only used in the built app; the script falls back to your system's monospace font.

## Publishing a release

1. Bump `VERSION` in `geraet.py` (and its in-app `CHANGELOG` list).
2. Add a `## X.Y.Z` section to `CHANGELOG.md`; it becomes the release notes.
3. Commit and push to `main`.

GitHub Actions (`.github/workflows/release.yml`) notices the new version, builds the app, checks the build reports that version, and publishes release `vX.Y.Z` with `Geraet`, `Geraet.sha256` and an old-name copy (`NovelAI-Desktop`) for v1.6.x updaters. Pushes that don't change the version do nothing. Installed copies pick the release up on their next launch.

## Credits

Fonts: [VT323](https://fonts.google.com/specimen/VT323) and [IBM Plex Mono](https://github.com/IBM/plex), both under the SIL Open Font License (see `fonts/`).
