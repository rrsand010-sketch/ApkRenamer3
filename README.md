# APK Renamer 3.0 — rebuild project

This is a clean Android rebuild inspired by the uploaded APK. The old APK's compiled bytecode and resources are not a recoverable substitute for its original project, so this is a fresh implementation rather than a byte-for-byte upgrade.

## Included
- Modern Jetpack Compose / Material 3 interface
- Multi-file APK picker using Android's Storage Access Framework
- APK metadata inspection (app label, package name, version and file size)
- Search across file name, app label and package name
- Rename templates: `{name}`, `{version}`, `{package}`, `{original}`
- Per-file rename with provider capability/error handling
- Light/dark theme toggle
- No broad storage permission; files are user-selected

## Build
The GitHub Actions workflow builds a debug APK automatically on push to main. Open the Actions tab and download the ApkRenamer-3.0-debug artifact when it succeeds.

This is a clean rebuild, not the recovered original source. Rename support depends on the selected document provider.
