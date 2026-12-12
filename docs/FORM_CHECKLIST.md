# Project-form checklist → where it is implemented

Every item of the course self-assessment form, with the file that implements it
and how to show it during the presentation.

## Mobile app features

| Form item | Implementation | How to demo |
|---|---|---|
| **GPS** | `android/.../data/sensors/LocationRepository.kt`: `FusedLocationProviderClient` wrapped in a `callbackFlow` | Capture screen shows the live GPS fix ± accuracy; every observation stores its position; *Open in Maps* in the detail screen |
| **MEMS sensors** | `android/.../data/sensors/OrientationRepository.kt`: rotation vector (fused), accelerometer + magnetometer (TRIAD fallback with `getRotationMatrix`), gyroscope + accelerometer **complementary filter** written by us, “steady” detection from the accelerometer variance. Math in `domain/OrientationMath.kt` (unit tested) | Compass, bubble level, pitch from the rotation vector vs complementary filter, slope %, “hold still” warning |
| **2D graphics** | `android/.../ui/components/Graphics.kt`: Compose `Canvas` compass rose with unwrapped heading animation, bubble level, ML Kit bounding boxes, latency bar chart with p95 whiskers | Capture screen and Benchmark screen |
| **CameraX** | `android/.../ui/screens/CameraScreen.kt`: `Preview` + `ImageAnalysis` + `ImageCapture` bound to the lifecycle with `ProcessCameraProvider` | Live preview, live detection, photo capture |
| **Notifications** | `android/.../notifications/Notifier.kt` (channel, runtime `POST_NOTIFICATIONS` permission), used by `CameraViewModel`, `SyncWorker`, `BenchmarkViewModel` | Notification after each analysis, after background sync, at the end of a benchmark |
| **Coroutines / Flow** | Everywhere: `callbackFlow` (sensors, GPS, Firebase auth, Firestore snapshots), `StateFlow` + `stateIn(WhileSubscribed)` in every ViewModel, `viewModelScope`, `suspend` Retrofit/Room/Firebase calls, `async` for parallel on-device inference (`AnalysisService.analyzeOnDevice`), `flow {}` benchmark progress, `CoroutineWorker` | Explain the data flow in `ui/ViewModels.kt` |
| **REST API services** | Retrofit `data/remote/Apis.kt`: edge API, cloud API (through the Load Balancer), **external Open-Meteo weather API** | Weather card in the detail screen; tier switch |
| **Other features** | WorkManager background sync with network constraint and exponential back-off (`sync/SyncWorker.kt`); runtime permissions; FileProvider CSV export/share; Jetpack Navigation with bottom bar and typed argument; battery measurement with `BatteryManager` | History → Sync; Benchmark → Export CSV |

## Processing

| Form item | Implementation |
|---|---|
| **OpenCV or image processing** | On the phone: `ml/OpenCvProcessor.kt` (OpenCV 4.10 Android: grayscale, Gaussian blur, Canny, Laplacian sharpness). On edge and cloud: `server/edgelens_core/processing.py` (resize, Laplacian, Canny, k-means dominant colour, Haar face detection, **face blurring for privacy**) |
| **ML Kit** | `ml/MlKit.kt`: object detection in STREAM mode on CameraX frames (live boxes) + image labeling on the captured photo |
| **On-device LLM or NN model** | `ml/TfliteClassifier.kt`: MobileNet v1 (ImageNet) `.tflite` executed with the **LiteRT** runtime (quantized uint8 or float). The model is downloaded by the Gradle task `downloadModel`. The same model runs on edge and cloud with `ai-edge-litert` (`server/edgelens_core/classifier.py`) |
| **Other libraries** | Retrofit + OkHttp + Gson, Play Services Location, Pillow (Cloud Function), Flask/gunicorn, NumPy, matplotlib |

## Storage

| Form item | Implementation |
|---|---|
| **Local DB (Room, file, …)** | Room: `data/local/` (observations + benchmark runs, Flow queries, KSP). Photos as files in `filesDir/photos`. Edge: SQLite outbox (`server/edge/store.py`) |
| **External cloud storage** | Cloud Storage for Firebase / GCS bucket: `data/firebase/FirebaseCloudRepository.kt` (direct upload) and `server/cloud/repository.py` (`GcpRepository`) |
| **Other** | Jetpack DataStore for settings (`data/settings/SettingsRepository.kt`) |

## Architecture and quality

| Form item | Implementation |
|---|---|
| **MVVM architecture** | View = composables in `ui/screens`, ViewModel = `ui/ViewModels.kt` (StateFlow, unidirectional data flow), Model = repositories in `data/` + pure domain in `domain/`. Manual DI in `di/AppContainer.kt` |
| **Unit tests** | Android (JUnit + coroutines-test): `app/src/test/...` — `OrientationMathTest`, `BenchmarkStatsTest`, `OffloadingPolicyTest`, `LabelCodecTest`, `HistoryViewModelTest` (ViewModel with a fake repository). Python (pytest): `server/tests/` (16 tests: processing, edge API, store-and-forward, cloud API, auth) and `functions/thumbnail/test_main.py` |
| **Other** | Offline-first repository pattern, interfaces for testability (`ObservationStore`), spec-driven development files (`SPEC.md`, `TASKS.md`, `AGENTS.md`), incremental Git history with tags |

## Cloud services

| Form item | Implementation |
|---|---|
| **Firebase** | Firebase Auth, Cloud Firestore (realtime feed with snapshot listener), Cloud Storage for Firebase, Security Rules (`firebase/*.rules`) |
| **Authentication** | Firebase Auth email/password + anonymous (`data/firebase/AuthRepository.kt`); the ID token is sent as `Authorization: Bearer` to edge and cloud and verified with `firebase-admin` (`server/edgelens_core/auth.py`); edge→cloud uses a shared key |
| **VM / Container** | Docker images (`server/Dockerfile.edge`, `server/Dockerfile.cloud`); Compute Engine VMs (Container-Optimized OS) running the container (`infra/terraform/compute.tf`); edge in Docker on the PC (`docker-compose.yml`) |
| **Serverless** | Cloud Run service `edgelens-api` (`cloudrun.tf`) + Cloud Function 2nd gen triggered by Cloud Storage (`functions/thumbnail`, `function.tf`) |
| **Autoscaling** | Regional Managed Instance Group + CPU autoscaler 1→3 VMs (`compute.tf`); Cloud Run 0→5 instances |
| **Load Balancer** | Global external Application Load Balancer: `/api/*` → Cloud Run serverless NEG, everything else → VM group (`loadbalancer.tf`) |
| **Database** | Cloud Firestore (`database.tf`), aggregated stats with atomic `Increment` |
| **Terraform** | Whole cloud tier in `infra/terraform/` (APIs, Artifact Registry, IAM, Firestore, Cloud Run, MIG, autoscaler, LB, Function, Firebase rules) |
| **Other** | Artifact Registry, Cloud Build (`server/cloudbuild.yaml`), Eventarc, Firebase Security Rules, health checks + auto-healing |

## Edge tier (required)

`server/edge/` — Flask in Docker on your PC, between the phone and the cloud:

* `/analyze`: same OpenCV + LiteRT pipeline as the cloud, at LAN latency
* `/observations`: **privacy filter** (faces blurred before leaving the LAN), **data reduction** (resize + JPEG re-encoding, ~95 % bandwidth saved), local SQLite cache, **store-and-forward** to the cloud with retries when the cloud is down
* `/stats`: bandwidth saving and pending uploads (evaluation)

## Evaluation (project requirement 5)

* App *Benchmark* screen: latency (mean/median/p95/std), compute vs network split, uploaded bytes, battery charge per run on DEVICE / EDGE / CLOUD; deadline-based offloading model from the slides (`domain/OffloadingPolicy.kt`)
* `evaluation/analyze.py`: tables + plots from the exported CSV
* `evaluation/load_test.py`: concurrency test against edge and the cloud LB (requests per VM instance shows load balancing/autoscaling)

## Not code (do them yourself)

* **Skill badges** on Google Cloud Skills Boost (1 point each)
* **Flipped classroom** item of the form
