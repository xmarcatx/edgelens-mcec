# EdgeLens - Specification

## Overview
Android app (Kotlin, Jetpack Compose) to capture geo-referenced photo observations and analyse
them on three tiers (device, edge PC, cloud), comparing latency, bandwidth and energy.

## Functional requirements
- FR1 Sign in with email/password or as guest (Firebase Authentication).
- FR2 Live camera preview with on-device object detection boxes (CameraX + ML Kit).
- FR3 Live sensor overlay: GPS position, heading, pitch/roll, slope, steadiness (MEMS).
- FR4 Capture a photo and analyse it on DEVICE, EDGE, CLOUD or AUTO (deadline-based policy).
- FR5 Analysis = classification (LiteRT MobileNet, ML Kit labels) + OpenCV metrics
  (sharpness, brightness, edge density) + face count (edge/cloud).
- FR6 Store every observation locally (Room) with position, orientation, current weather (REST).
- FR7 Upload in background: Mobile → Edge → Cloud; fallback Mobile → Firebase.
- FR8 Edge: blur faces, reduce the image, cache, store-and-forward to the cloud.
- FR9 Cloud: store documents in Firestore and images in Cloud Storage; generate thumbnails (serverless).
- FR10 History of local observations + realtime cloud feed of all users.
- FR11 Detail screen with OpenCV grayscale/edges views, map link, notes, delete.
- FR12 Benchmark: N runs per tier, statistics, chart, CSV export.
- FR13 Notifications for analysis, sync and benchmark completion.
- FR14 Settings: edge URL, cloud URL, deadline; test connections; sign out.

## Technical requirements
- Kotlin, Jetpack Compose, MVVM, StateFlow, coroutines; minSdk 26, targetSdk 36.
- Room, DataStore, WorkManager, Retrofit, Firebase (Auth, Firestore, Storage).
- OpenCV, ML Kit, LiteRT. Edge: Python/Flask/OpenCV in Docker.
- Cloud on Google Cloud via Terraform: Cloud Run, MIG + autoscaler, HTTP LB, Firestore,
  Cloud Function, Artifact Registry.

## Acceptance criteria
- Unit tests pass (`./gradlew testDebugUnitTest`, `pytest`).
- The app works with the edge unreachable (device analysis + Firebase fallback).
- Benchmark produces a CSV that `evaluation/analyze.py` turns into tables and plots.
