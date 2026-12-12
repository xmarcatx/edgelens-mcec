# Project instructions for coding agents

## Structure
- Android app: `android/app/src/main/java/it/uniroma1/edgelens/`
  - `domain/` pure Kotlin (no Android imports), unit tested
  - `data/` repositories, Room, Retrofit, Firebase, sensors, settings
  - `ml/` OpenCV, LiteRT, ML Kit
  - `ui/` composables (`screens/`, `components/`) and `ViewModels.kt`
  - `di/AppContainer.kt` manual dependency injection
- Python: `server/edgelens_core` (shared), `server/edge`, `server/cloud`, tests in `server/tests`
- Infrastructure: `infra/terraform`; Cloud Function: `functions/thumbnail`

## Architecture rules
- MVVM with unidirectional data flow: ViewModels expose `StateFlow`, composables are stateless.
- Room is the single source of truth; network uploads only through `ObservationRepository`.
- Wrap callbacks (sensors, location, Firebase listeners) with `callbackFlow` + `awaitClose`.
- Heavy work off the main thread (`Dispatchers.Default` for CPU, `Dispatchers.IO` for network).
- Keep edge and cloud on the same `edgelens_core` code (fair comparison).

## Coding rules
- Prefer immutable data classes and pure functions in `domain/`.
- Add unit tests for every new pure function; run `./gradlew testDebugUnitTest` and `pytest`.
- One task of TASKS.md at a time; build, test, update TASKS.md, commit; ask for review before the next task.
