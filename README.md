<img src="docs/logo.svg" alt="DiveFlowDesigner logo" width="96" align="right">

# DiveFlowDesigner

A free, open-source planner for formation skydives. Build the formation, sequence the points of the
dive, load the plane and brief the team, on Android or in a browser.

**Try it now: [skydive.rosso.ws](https://skydive.rosso.ws)** (nothing to install, no account needed).

**Android app: [download the latest APK](https://github.com/hrossoo/DiveFlowDesigner/releases/latest)**
from the Releases page. Open the file on your phone or tablet and allow your browser or file app to
install it when Android asks. It needs Android 8.0 or newer. It is not on the Play Store, so updates
are manual: download the newer APK and install it over the old one; your jumps are kept.

![Front page with a moving preview and the options for starting a jump](docs/home.png)

## What it does

| | |
|---|---|
| **Build formations** | Drag jumpers into place, or drop in a ready-made star, donut, diamond, zipper or line. Start with any number of jumpers (type it in), such as a 4-way, 6-way or 10-way base, as FS (belly), head-up, head-down or mixed sequentials. |
| **Big-ways** | Generate a head-up or head-down big-way the way record plans are drawn: a round base, pods (first, second and third stinger and a closer), spines built in opposite pairs, and ribs on each spine. An 8-way base with pods and 8 spines of 4 ribs is a 200-way. |
| **Stacked wingsuit flocks** | Build a wingsuit formation as a vertical wall of rows and see it from behind, where flyers are dragged up, down and sideways. |
| **The plane as the first frame** | Add a plane and the dive starts in it: everyone is put on a plane and seated nearest the door, and playing the dive begins in the cabin. |
| **Side view** | Head-up, head-down and mixed dives can be seen from the side, and each flyer dragged up or down to stack a formation at different levels. |
| **Body positions** | Belly, head-up (sit or stand), head-down, or mixed head-up and head-down. |
| **Horizontal flying** | Wingsuit flocks, canopy formations (CRW, drawn from the front) and XRW (canopies with wingsuits). Slot formations: vee, echelon, line abreast, stack, wedge and diamond. |
| **Grips** | Hands turn green when a grip is closed and amber when the gap can be closed. "Take grips" closes every gap a real arm could reach. |
| **Snapping** | Two switches in the editor: snap to grid (quarter-metre steps) and snap to grips (a jumper dropped close to a grip lands exactly on it). |
| **Symmetry** | Build one section and repeat it around the centre in 2 to 10 parts, mirrored if you like. |
| **Points** | Multi-point dives with animated moves between points. The puzzler re-slots people so everyone flies the shortest way without changing the pictures. |
| **Tunnel check** | Overlay a 12 to 32 ft wind tunnel and see whether the formation fits. |
| **People and planes** | Roster, one slot per person, plane capacity warnings, a door-size comparison between aircraft types, and a cabin layout for seating the load. |
| **Loads** | Give jumps a load or time; anyone booked on two jumps of the same load is flagged. |
| **Dive builder** | Draw competition rounds by association, discipline and class: USPA 4-way, 8-way, 10-way and 16-way FS, 4-way VFS and 2-way MFS with their classes, plus the international Open classes. Or turn any of your own jumps into a pool. |
| **Brief and share** | Full-screen presentation mode (works with a Bluetooth clicker), picture export, an animated GIF of the dive, a PDF dive manual, and a narrow manifest picture sized for 58 mm receipt printers. |
| **Online (optional)** | Sign in with Google to keep jumps in your account, publish them (private, anyone with the link, or public), share a private jump with chosen people by email, group jumps into collections, and browse the dive flows others have published, which are also listed on the front page. |
| **Send a jump** | Share a link that carries the whole jump (anyone who opens it gets their own copy on the website), or send the jump file. |
| **Skydive Designer files** | Open `.jump` files saved by the Skydive Designer app, and (experimentally) save a jump in that format. |

![Editor with a 4-way star, grips closed](docs/editor.png)

![A 10-way head-down base](docs/base-10-way-head-down.png)

![A 6-way canopy formation, drawn from the front](docs/canopy-wedge.png)

## Your data

Jumps are stored on your own device: in the app's private storage on Android, and in the browser's
local storage on the web. There are no ads and no tracking, and nothing is sent to a server unless
you sign in and choose to save a jump online (see the [privacy notice](https://skydive.rosso.ws/privacy.html)).
Accounts are optional. Clearing a browser's site data deletes the jumps kept there, so share the jump file
(`.fplan`, plain JSON) if you want a copy.

The full [privacy notice](https://skydive.rosso.ws/privacy.html) and [terms of use](https://skydive.rosso.ws/terms.html)
are on the website (sources in `app/src/wasmJsMain/resources/`).

## Good to know

- **Plane figures are a starting point.** Only the Twin Otter and Caravan door sizes come from
  published figures. The other aircraft are marked "approximate" in the app. Every figure can be
  edited per plane; measure your own aircraft if it matters.
- **Pool pictures are a work in progress.** Formation names and class rules follow the USPA
  Skydiver's Competition Manual, chapter 9 (November 2026 edition). The 4-way FS, 8-way FS, 4-way VFS and
  2-way MFS pools (every random and both ends of every block) have first-draft pictures, drawn in this project's own
  style; the 10-way and 16-way pools start as a plain round for you to arrange. The pictures do not say who flies which slot. Always check a draw
  against your event's current rules.
- **The website needs a recent browser:** Chrome 119, Firefox 120, Safari 18.2, or newer.
- This is a planning aid. It does not replace a briefing, a dirt dive or the judgement of the
  people organising the jump.

## Build it yourself

You need JDK 17 and, for the Android app, the Android SDK.

```sh
./gradlew :engine:jvmTest                 # unit tests
./gradlew :app:assembleDebug              # Android app: app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:wasmJsBrowserDistribution  # website: app/build/dist/wasmJs/productionExecutable
```

The website is plain static files. Serve the output folder with any web server that sends `.wasm`
files as `application/wasm`.

Release APKs are signed with a key that is not in this repository. `./gradlew :app:assembleRelease`
without a `keystore.properties` file produces an unsigned APK; a debug build is the easy way to try
your own changes on a device.

## How the code is laid out

- `server/`: the online service (accounts, saved and published jumps, collections). Kotlin on the JVM with SQLite.
- `engine/`: the model and all the logic (formations, grips, snapping, symmetry, undo, puzzler,
  tunnel fit, dive pools, planes and seating, manifest, file format). Plain Kotlin with unit tests,
  shared by every platform.
- `app/`: the user interface, written once with Compose Multiplatform.
  - `src/commonMain`: every screen and the drawing code.
  - `src/androidMain`: the Android pieces (files, share sheet).
  - `src/wasmJsMain`: the browser pieces (local storage, downloads).

## The online service

`server/` is a small web service for accounts and online jumps: sign in with Google, keep jumps in
your account, publish them as private, unlisted or public, share a private jump with chosen people
by email, and group jumps into collections. It stores everything in one SQLite file. It has a test
suite, runs at `skydive.rosso.ws/api`, and the website and the Android app both talk to it.

```sh
./gradlew :server:test
DFD_GOOGLE_CLIENT_IDS=<your Google OAuth client id> ./gradlew :server:run
```

Names of the people on a jump are removed when it is stored online unless the owner chooses to keep them.

## Not built yet

- Comments for the people a jump is shared with.
- Pictures for the official dive pools are first drafts (4-way and 8-way FS, VFS and MFS) and still being checked against the rule books; 10-way and 16-way are not drawn.
- The side view is for laying out levels: grips are not checked there, and exports show the view from above.
- Printing straight to a Bluetooth thermal printer. For now, export the receipt-width manifest
  picture and print it from the printer's own app.

## Contributing

Issues and pull requests are welcome, especially measured door sizes and cabin layouts for jump
planes, and corrections from people who organise big-ways.

## Support

DiveFlowDesigner is free. If it saves you time at the dropzone, you can support it through the
**Sponsor** button at the top of this repository.

## Licence

GPL-3.0-or-later; see [LICENSE](LICENSE). You may use, study, share and change this program.
Versions you distribute must stay under the same licence.

DiveFlowDesigner is an independent project and is not affiliated with any other skydive planning product.
