# ----------------------------------------------------------- service accounts
resource "google_service_account" "run" {
  account_id   = "edgelens-run"
  display_name = "EdgeLens Cloud Run API"
}

resource "google_service_account" "vm" {
  account_id   = "edgelens-vm"
  display_name = "EdgeLens analysis VMs"
}

resource "google_service_account" "fn" {
  account_id   = "edgelens-fn"
  display_name = "EdgeLens thumbnail function"
}

locals {
  workload_sas = {
    run = google_service_account.run.email
    vm  = google_service_account.vm.email
    fn  = google_service_account.fn.email
  }
}

# Firestore access for all workloads
resource "google_project_iam_member" "datastore_user" {
  for_each = local.workload_sas
  project  = var.project_id
  role     = "roles/datastore.user"
  member   = "serviceAccount:${each.value}"
}

# Read/write images in the Firebase bucket
resource "google_storage_bucket_iam_member" "images_rw" {
  for_each = local.workload_sas
  bucket   = var.images_bucket
  role     = "roles/storage.objectAdmin"
  member   = "serviceAccount:${each.value}"
}

# VMs pull the image from Artifact Registry and write logs
resource "google_project_iam_member" "vm_roles" {
  for_each = toset(["roles/artifactregistry.reader", "roles/logging.logWriter", "roles/monitoring.metricWriter"])
  project  = var.project_id
  role     = each.value
  member   = "serviceAccount:${google_service_account.vm.email}"
}

# Eventarc -> Function
resource "google_project_iam_member" "fn_roles" {
  for_each = toset(["roles/eventarc.eventReceiver", "roles/run.invoker"])
  project  = var.project_id
  role     = each.value
  member   = "serviceAccount:${google_service_account.fn.email}"
}

# Cloud Storage service agent must publish to Pub/Sub for storage triggers
data "google_storage_project_service_account" "gcs" {}

resource "google_project_iam_member" "gcs_pubsub" {
  project = var.project_id
  role    = "roles/pubsub.publisher"
  member  = "serviceAccount:${data.google_storage_project_service_account.gcs.email_address}"
}
