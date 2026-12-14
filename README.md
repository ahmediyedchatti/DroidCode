# CodeIDE

Multi-module Gradle skeleton (Kotlin DSL, version catalog).

## First run
1. Open the folder in Android Studio (Koala or newer). It will generate
   `gradlew` and the wrapper jar, or run `gradle wrapper --gradle-version 8.9`.
2. Termux's `terminal-emulator` and `terminal-view` are already copied in (GPLv3,
   see LICENSE-TERMUX.md; this app must be GPLv3 too). Their Java packages stay
   `com.termux.terminal` / `com.termux.view` so upstream fixes merge easily.
3. Rename `com.shadowlord.codeide` to your real package (Android Studio: Refactor > Rename package).
4. Sync and run `:app`. It opens the Android system shell (`/system/bin/sh`) in a terminal.
   Android Studio will offer to install NDK 26.1.10909125 on first sync.

## Modules
app, core:{workspace,filesystem,process}, editor, explorer, terminal,
search, git, lsp, palette, terminal-emulator, terminal-view

targetSdk = 28 on purpose (binary execution from app data). Not Play-compatible.
