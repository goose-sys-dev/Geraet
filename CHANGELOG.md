# Changelog

## 2.8.0
- **Outbreak and the Transform viewer have moved to their own app, Turncoat**, on Android, PC (AppImage) and iPad. Get it from this repo's *Turncoat* releases (tagged `turncoat-v…`). The Game and TF tabs are gone from Gerät.
- Pictures drawn for Outbreak in Gerät aren't carried over; Turncoat draws its own.

## 2.7.0
- **Android: Transform tab** (**TF** in the menu). A viewer for a character's change, stage by stage:
  - **Stages:** a strip of all five stages; tap one, use **Next stage**, or **Play the whole change**, with a flash and shake at each step.
  - **Actions** (Blow, Lunge, Dodge, Reset), **events** (Calm, Heat Wave, Blood Moon, Relief) and **moods** (Cool, Smug, Sweet, Pout, Eye roll, Scared, Glare). Each mood is drawn once per stage and kept.
  - **Speech:** write lines for each stage or have the story AI draft them. They pop up in a speech bubble as the stages play.
- **Your own characters:** press **+ New character** in the Game or Transform tab, or **Copy & edit** any survivor. Give them a name, role, looks (NovelAI tags), which monster they turn into, an ability and stats. They're playable in Outbreak too.
- **Full-size stage viewer:** tap any portrait to see every stage full screen. Pinch to zoom, **Save** to your gallery, send one or all stages **to Stitch**, or **Redraw** one you don't like.
- **Steadier transformations:** each stage is now drawn from the stage before it with the same seed, so a changed survivor no longer flips back to looking human between turns.
- **Fix:** locking a door could crash the app when the button was tapped twice or after the room had changed. Out-of-date taps are now ignored, and any error shows a message instead of closing the app.
- The PC and iPad versions don't have these yet.

## 2.6.0
- **Android: Outbreak** (the new **Game** tab). A turn-based survival game: werewolves and dragons are loose in town, and their bite is catching.
  - **Survivors:** pick from nine adults, each with their own stats and ability.
  - **Your turn:** move between rooms, search them, lock doors, fight back, recruit followers, and work on the 5 bus locks to escape.
  - **Infection:** every hit fills your infection bar. When it fills, you change, through four stages, until you're a werewolf or a dragon yourself.
  - **Events:** monster gas, supply drops, blackouts, full moons and new monsters keep things tense.
  - **Pictures:** NovelAI draws each survivor and each of their transformation stages as they happen, using Precise Reference so they stay recognisable. You can turn this off.
  - **Story:** the story AI can narrate every round, and **Continue it in the Story tab** turns the run into a story.
- The PC and iPad versions of Outbreak come later.

## 2.5.1
- Android/iPad: the tag browser's **Add** button no longer hides behind the navigation bar. It's also at the top next to Close as soon as you pick a tag. The scenario browser keeps clear of the system bars too.

## 2.5.0
- **Tag browser:** press **Tags…** next to the prompt. It has three sections: art styles and mediums, artists, and all tags. Search finds a word anywhere in the name ("watercolor" finds *watercolor pencil (medium)* too), and each tag shows how often it's used. Add puts it in the prompt you were typing in, and artists go in as `artist:name`.
- **Fuller suggestions:** when NovelAI suggests only a few tags, the pop-up tops up from Danbooru's tag list. Type `artist:` and a few letters to look up artists.
- The tag data comes from Danbooru's public tag list (names and counts only, no images), the tagging style NovelAI's image models use.

## 2.4.2
- Android: fixed "Failed to allocate … until OOM" after generating lots of images in one session. Gerät now keeps the newest 24 images of the session in memory and asks Android for more room. Older ones drop off the strip but stay in Pictures/NovelAI if saving is on.

## 2.4.1
- The project moved to [goose-sys-dev/Geraet](https://github.com/goose-sys-dev/Geraet). Update checks switch there automatically, and no GitHub token is needed any more.
- Includes everything from 2.4.0, which never got its own release.

## 2.4.0
- **Story start page** ("Let's start writing!"): give the story a genre and tags (with 🎲 for ideas), choose **Storyteller** or **Text Adventure**, or pick a scenario. New ▸ brings it back.
- **Text Adventure mode:** type what you do, choosing Do ("open the door"), Say ("hello?") or Story (narration), and the AI carries on. Undo takes the action back so you can edit it.
- **Scenarios:** 12 built-in starters across fantasy, sci-fi, mystery, horror, cosy, cyberpunk and more. Shuffle for new picks, or open *View all* to search them.
- Fill in a scenario's blanks (names and so on) before starting.
- Import NovelAI `.scenario` files, placeholders included. *Save as scenario* adds your own story to the list.
- Genre and tags go at the top of Memory as `[ Tags: …; Genre: … ]`, the header NovelAI recommends.

## 2.3.1
- On the 3D tab, the status bar shows your Meshy credits instead of Anlas (desktop, Android and iPad).
- New theme: **Frutiger Aero (dark)**: night-sky glass, glossy blue buttons and the green Generate button.

## 2.3.0
- **Meshy 3D** (new 3D tab, F5 on desktop): turn an image, several views of the same thing, or a text description into a 3D model. Then retexture it, remesh or convert it, rig it as a character, and animate it from Meshy's animation library or from a text description of a motion.
- Right-click any image (More ▾ on Android and iPad) → *Make 3D model*. A whole batch can go in as up to 4 views.
- A built-in 3D viewer on desktop, Android and iPad: spin, zoom, and play the model's animations.
- Finished models are downloaded straight away into your 3D library (Meshy deletes its copies after 3 days), with GLB plus any of FBX, OBJ, USDZ, STL, 3MF or Blend.
- The credit cost shows before you start, and your Meshy credit balance is in the corner. Needs a Meshy API key, which requires a Meshy Pro plan or higher (Settings → Meshy).

## 2.2.1
- Precise Reference now works on **V5** Curated and Full (desktop, Android and iPad).
- New **Outfit** reference type (V5), and a **Prefer same outfit** switch for Character and Character & Style.
- On V5, Strength goes up to 5 and there's no Fidelity slider, matching NovelAI.

## 2.2.0
- **Gerät for iPad**: every feature of the Android app, with the two-pane tablet layout. Install `Geraet.ipa` with SideStore (see the README).
- Images save to Photos and to Files → Gerät. Share and Send to PC use the iPad share sheet (KDE Connect, AirDrop and so on).
- Android and iPad now share one codebase, so both get the same features from here on.

## 2.1.1
- GOOSE.SYS pecks at a slice of bread while you wait for an image.
- Timers: each image's time and the batch total, live while generating and kept in the image info.
- Send to phone / PC with KDE Connect (right-click an image, or More ▾ on Android). Works for whole batches and stitched images.
- New themes: Frutiger Aero, Frutiger Metro, Soviet and Vaporwave. The goose dresses up for each one.

## 2.1.0
- **References** (NovelAI, V4.5): Precise Reference keeps a character, a style, or both; Vibe Transfer borrows an image's overall feel. Add images in the Images tab's References box, or right-click any result → *Use as reference*. Costs show on the Generate button: about 5 Anlas per image per Precise Reference; 2 Anlas once per new vibe (encoded vibes are cached and reused free). NovelAI hasn't enabled either for V5 yet.
- **Local engine with LoRAs**: connect Gerät to ComfyUI running on your PC (Settings → Local engine). Your checkpoints appear in the model list as *Local · …*, with a LoRAs box to stack LoRAs at any weight, CLIP skip, live previews, img2img and batches. No Anlas.
- **Browse Civitai** for LoRAs (filtered by base model, mature results off by default), see trigger words, and download straight into ComfyUI's LoRA folder. *+tags* adds a LoRA's trigger words to your prompt.
- Android: References and the local engine too (point it at your PC's address; LoRA downloads happen on the desktop).

## 2.0.0
- **Gerät for Android**, phones and tablets: Images (live preview, Anlas cost, batches, zoom, tag suggestions, img2img, characters), Story, Chat, Stitch and DeviantArt upload, in the same retro themes with GOOSE.SYS. Phones get one scrolling page; tablets get the two-pane desktop layout.
- Images save to Pictures/NovelAI and can be shared to other apps.
- Built-in updater on Android too: it checks this repo's releases and installs `Geraet.apk` updates.
- Desktop app unchanged apart from the version.

## 1.9.0
- DeviantArt tag suggestions: type 3+ letters in the upload window's Tags box for DeviantArt's own tags (↑/↓, Tab/Enter, Esc).
- Needs the "browse" permission: after updating, click Settings → DeviantArt → **Link account** once more. The app tells you if your link is missing it.

## 1.8.0
- New logo: the Gerät unit (screen, speaker grille, two status lamps). Proper app icons from 16 px to 256 px, plus a scalable one.
- Meet **GOOSE.SYS**, the mascot: in the status bar (idle / working / done / error), the empty image viewer, error messages, "What's new" and the boot screen.
- The Stitch tab's empty viewer now explains how to add images.

## 1.7.0
- **Renamed to Gerät** (was NovelAI Desktop). Settings, prompts, tokens and the DeviantArt link carry over automatically; the old menu entry is replaced.
- Updates now come from this repo's GitHub Releases.

## 1.6.1
- Updater can read releases from a private GitHub repo (with a read-only token).

## 1.6.0
- Built-in updater: finds newer versions in Downloads or on GitHub Releases; one click to install and restart.
- Version shown in the title bar and status bar; "What's new" after each update.

## 1.5.0
- Stitch tab: join images vertically or side by side, lossless PNG export.
- Upload to DeviantArt (Sta.sh or gallery) with AI labelling and NoAI.

## 1.4.0
- img2img: use any image as a base with Strength and Noise.

## 1.3.0
- Tag suggestions while typing prompts.
- Retro terminal themes (green / amber), scanlines, boot screen.
- CRT static when switching between images in a batch.

## 1.2.0
- Anlas cost on the Generate button, with the actual amount used afterwards.
- Batches grouped in history.
- Zoomable, pannable image viewer.

## 1.1.0
- Live step-by-step preview while generating.
- Fix: seeds above 2³¹ were saved incorrectly.

## 1.0.0
- First version: image generation, story writing and chat with NovelAI.
