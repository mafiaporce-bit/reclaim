# RECLAIM — Advanced Photo & Video Recovery

Native Android app (Kotlin, Jetpack Compose, Material 3, Room, Media3) that finds every photo and video that **still survives** on an Android phone: Recycle Bin items, hidden and `.nomedia` folders, renamed or extension-less files, app media folders, thumbnails, backup folders, SD cards and USB drives. It also flags damaged files.

Copyright © 2026 Jim Porce Sumicad. All rights reserved. Developed by **JPSums**

## Part 1 (this build)
- Quick Scan: Android media index (including Recycle Bin), DCIM, Pictures, Movies, Download, Bluetooth, Android/media (WhatsApp, Telegram…), Android/.Trash
- Deep Scan: every readable file on internal storage and mounted SD/USB volumes, identified by **file signature** (JPEG, PNG, GIF, WEBP, HEIF, AVIF, BMP, TIFF, DNG/RAW, MP4, MOV, M4V, 3GP, MKV, WEBM, AVI, MPEG, TS)
- Structure checks (JPEG end marker, PNG IEND, MP4/MOV box walk with moov/mdat checks, RIFF size) → "Partially damaged" with the exact reason
- Honest classification: Recycle Bin, Original available, Backup available, Thumbnail only, Partially damaged, Existing media, Unverified
- Dates with their source (EXIF, video metadata, media index, filename, file modified); uncertain dates are marked
- Duplicates by SHA-256
- Real thumbnails: EXIF rotation, partial decoding, embedded thumbnails, embedded JPEG streams, video frames that skip black frames, filmstrips
- Gallery: 2/3/4 columns, month grouping, search, filters (type, status, source, date range, year, month, size, resolution, hidden, duplicates), sorting, multi-select
- Full-screen viewer with pinch/double-tap zoom and swipe; ExoPlayer video playback with seek bar and filmstrip jump
- Recovery: byte-for-byte copy to Pictures/RECLAIM & Movies/RECLAIM or any folder / SD card / USB drive, never overwrites, SHA-256 verified, duplicate prevention, history
- Restore Recycle Bin items with Android's own approval dialog
- Foreground service, pause/resume/cancel, thermal and battery throttling, no internet permission

## Part 2 (next)
Historical engine extras (custom range, backup records), Cloud & Backup center, Media Repair Studio, AI enhancement, Future protection, CSV history export.

## Build
Pushing to `main` runs GitHub Actions: unit tests, then `assembleDebug`. The APK is attached to the **latest** release and as a workflow artifact.

Local: open in Android Studio (JDK 17) → Run, or `./gradlew assembleDebug`.

## Limits (by Android design)
A standard app cannot read raw storage blocks, encrypted deleted data, or other apps' private folders (`Android/data`, `Android/obb`). RECLAIM never fakes results.
