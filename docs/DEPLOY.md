# Setup and deployment, step by step

Prerequisites: Android Studio (recent), Docker Desktop, Python 3.11+, `gcloud` CLI,
Terraform ≥ 1.5, a Google Cloud project with billing (free trial credits are enough).

> Costs: the VM group (1× e2-small), the Load Balancer and Cloud Run cost a few € per day.
> Run `terraform destroy` after the exam.

## 1. Firebase (2-tier part)

1. <https://console.firebase.google.com> → *Add project* (or use your existing GCP project).
2. *Build → Authentication* → enable **Email/Password** and **Anonymous**.
3. *Build → Firestore Database* → create (production mode, `europe-west1`).
4. *Build → Storage* → create the default bucket (same region). Note its name, e.g.
   `<project>.firebasestorage.app`.
5. *Project settings → Your apps → Android*, package **`it.uniroma1.edgelens`** →
   download `google-services.json` into `android/app/`.

## 2. Model (on-device + edge + cloud)

```bash
cd server
python -m edgelens_core.download_model models     # MobileNet .tflite + labels
```
Android downloads the same model automatically at build time (`downloadModel` Gradle task).

## 3. Edge node on your PC

```bash
cd server
# local test with a fake in-memory cloud:
EDGE_SHARED_KEY=change-me docker compose --profile local-cloud up --build
# with the real cloud (after step 4):
CLOUD_URL=http://<LB_IP>/ EDGE_SHARED_KEY=<same as terraform> AUTH_MODE=off docker compose up --build edge
curl http://localhost:5000/health
```
Find the PC address on the LAN (`ipconfig` / `ip addr`) and allow port 5000 in the firewall.
Phone and PC must be on the same Wi-Fi. With the emulator use `http://10.0.2.2:5000/`.

> `AUTH_MODE=firebase` on the edge requires Google credentials in the container
> (`GOOGLE_APPLICATION_CREDENTIALS`); `off` is fine for the demo on your LAN.

## 4. Cloud tier with Terraform

```bash
gcloud auth login && gcloud auth application-default login
gcloud config set project <PROJECT_ID>
cd infra/terraform
cp terraform.tfvars.example terraform.tfvars        # edit it
terraform init
# 4a. create the registry first
terraform apply -target=google_project_service.apis -target=google_artifact_registry_repository.edgelens
# 4b. build and push the cloud image with Cloud Build
cd ../..
gcloud builds submit server --config server/cloudbuild.yaml \
  --substitutions=_IMAGE=europe-west1-docker.pkg.dev/<PROJECT_ID>/edgelens/cloud:v1
# 4c. everything else
cd infra/terraform && terraform apply
terraform output cloud_url      # -> http://<LB_IP>/  (the LB needs ~5 minutes to become ready)
```
If you created Firestore from the Firebase console keep `create_firestore = false`.

Check: `curl http://<LB_IP>/health` (served by a VM) and `curl http://<LB_IP>/api/stats` (Cloud Run).

## 5. Android app

1. Open `android/` in Android Studio, let Gradle sync (the AI agent can fix version issues).
2. Optional `local.properties`: `edgelens.edgeUrl=http://<PC_IP>:5000/`, `edgelens.cloudUrl=http://<LB_IP>/`
   (they can also be changed in the app *Settings* screen).
3. Run on a **physical phone** (sensors, GPS and camera are much better than on the emulator).
4. Unit tests: `./gradlew testDebugUnitTest`.

## 6. Evaluation

1. Take a photo, open *Benchmark*, run 10–20 runs per tier, *Export CSV*.
2. `cd evaluation && pip install -r requirements.txt && python analyze.py <file>.csv --out results`
3. Load test: `python load_test.py --url http://<LB_IP> --image photo.jpg --requests 2000 --concurrency 32`
   and watch the MIG scale out in the console (*Compute Engine → Instance groups*).

## 7. Tear down

`cd infra/terraform && terraform destroy`
