# Formation Lab

Native Android app for planning formation skydives: lay out formations, sequence the points of a
dive, slot people and planes, brief from the screen, and share plans. An original app with its own
design and file format (`.fplan`, JSON).

- `engine/`: pure Kotlin model and logic (grips, symmetry, undo, slot puzzler, tunnel fit, dive
  pools, manifest, file format), with unit tests.
- `app/`: Jetpack Compose UI (jump list, editor, people/slots/planes, dive builder, presentation, exports).

## Build

```sh
export JAVA_HOME=$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home
./gradlew :engine:test          # unit tests
./gradlew :app:assembleDebug    # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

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
