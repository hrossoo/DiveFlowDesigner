# Formation Lab

Android app and website for planning formation skydives: lay out formations, sequence the points of a
dive, slot people and planes, brief from the screen, and share plans. An original app with its own
design and file format (`.fplan`, JSON).

- `engine/`: shared Kotlin model and logic (grips, symmetry, undo, slot puzzler, tunnel fit, dive
  pools, planes and seating, manifest, file format), with unit tests.
- `app/`: the user interface, written once with Compose Multiplatform and built two ways:
  an Android app and a website (Kotlin/Wasm). Shared code is in `src/commonMain`; the small
  Android-only and browser-only parts are in `src/androidMain` and `src/wasmJsMain`.

## Build

```sh
export JAVA_HOME=$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home
./gradlew :engine:jvmTest                 # unit tests
./gradlew :app:assembleDebug              # Android: app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:wasmJsBrowserDistribution  # website: app/build/dist/wasmJs/productionExecutable
```

The website is plain static files; serve the output folder with any web server. It keeps jumps
in the browser's local storage, has no accounts and sends nothing to a server. It needs a recent
browser (Chrome 119, Firefox 120, Safari 18.2, or newer).

## Plane figures

The plane catalog (`engine/.../Planes.kt`) has door sizes and typical loads. Only the Twin Otter and
Caravan doors come from published figures; the rest are flagged approximate and should be checked.
Every figure can be edited per plane in the app.

## Not built yet

- Online publishing, accounts, comments and collections (needs a server).
- Pictures for the official 4-way pool (the builder has the names only; drawn points start as a star).
- Animated GIF export and thermal-printer manifests.
- Double-booking checks across several jumps (within one jump a person can only hold one slot).

## Licence

GPL-3.0-or-later. See `LICENSE`. You may use, study, share and change this program; versions you
distribute must stay under the same licence.
