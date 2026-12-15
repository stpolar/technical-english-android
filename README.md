# Technical English Android

Offline-first Android app for workplace and technical English.

## Features
- Local SQLite storage; works offline.
- Add, edit, delete and favorite courses.
- Review counter and category filters.
- Import JSON arrays or CSV files.
- Import updates matching terms without resetting favorite/review history.

## Import formats
JSON array objects use the fields `term`, `meaning`, `example`, and `category`.

CSV header: `term,meaning,example,category`

## Build
Run `gradle assembleDebug` with JDK 17 and Gradle 8.9. APK: `app/build/outputs/apk/debug/app-debug.apk`.
