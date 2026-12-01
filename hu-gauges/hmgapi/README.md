# HMG-API mods for Stinger HU Gauges

Two [HMG-API](https://github.com/Open-HMG/HMG-API) mods (needs HMG-API 1.1.0 or newer on the head unit), both giving **Stinger HU Gauges** a tile in the stock all-apps menu and an "Open ..." entry in the car's star-key lists:

| Mod | What it does |
|---|---|
| `stinger-gauges-shortcut` | Tile + star key only. Install the NEMESIS app package `zubie.stinger-hu-gauges` first (it is the recommended route). |
| `stinger-gauges` | Bundles the APK too: HMG-API installs the app (`com.zubie.stingergauges`), the tile and the star key. Use **instead of** the NEMESIS app package (NEMESIS refuses both together). |

The two mods `conflict` with each other; pick one.

## Build

```
HMGAPI=/path/to/HMG-API KEY=/path/to/author.key APK=/path/to/app.apk sh hmgapi/build.sh
```

Needs a JDK, ImageMagick (tile pictures, made by HMG-API's `tools/mkicon.sh`), zip, python3 and a HMG-API checkout. Output goes to `hmgapi/out/` (git-ignored): the signed mod zips, and NEMESIS packages (`hmgapi.<mod id>`) made with HMG-API's `tools/mknemesismod.sh`.

**Keys:** the author key is yours. Generate it once, keep it outside this repository, and always sign updates with the same key. Never commit it (`.gitignore` blocks `*.key`, `private/`, keystores). Built APKs and zips are not committed either.

## Install through NEMESIS

1. HMG-API must already be installed (NEMESIS lists it as the package `hmgapi`).
2. Put the `*-nemesis.zip` contents (`NEMESIS.data` + `packages/`) on a FAT32/exFAT stick, or add the `*-nemesis-package.zip` files to a `type=list` stick, plug in while parked and confirm in NEMESIS.
3. Restart the head unit if told to, then pick the star-key entry in the car's star-key settings if wanted.

Not yet tested on a car. HMG-API's map for the Stinger (Kia kmc USA 260507) is listed as unchecked on a car.
