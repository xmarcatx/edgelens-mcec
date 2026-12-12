# Serverless: Cloud Function (2nd gen) triggered by new images in the Firebase bucket
data "archive_file" "thumbnail" {
  type        = "zip"
  source_dir  = "${path.module}/../../functions/thumbnail"
  output_path = "${path.module}/.build/thumbnail.zip"
  excludes    = ["test_main.py", "__pycache__", ".pytest_cache"]
}

resource "google_storage_bucket" "sources" {
  name                        = "${var.project_id}-edgelens-sources"
  location                    = var.region
  uniform_bucket_level_access = true
  force_destroy               = true
}

resource "google_storage_bucket_object" "thumbnail" {
  name   = "thumbnail-${data.archive_file.thumbnail.output_md5}.zip"
  bucket = google_storage_bucket.sources.name
  source = data.archive_file.thumbnail.output_path
}

resource "google_cloudfunctions2_function" "thumbnail" {
  name     = "edgelens-thumbnail"
  location = var.region

  build_config {
    runtime     = "python312"
    entry_point = "on_image_uploaded"
    source {
      storage_source {
        bucket = google_storage_bucket.sources.name
        object = google_storage_bucket_object.thumbnail.name
      }
    }
  }

  service_config {
    max_instance_count    = 3
    available_memory      = "512M"
    timeout_seconds       = 60
    service_account_email = google_service_account.fn.email
  }

  event_trigger {
    trigger_region        = var.images_bucket_location
    event_type            = "google.cloud.storage.object.v1.finalized"
    retry_policy          = "RETRY_POLICY_RETRY"
    service_account_email = google_service_account.fn.email
    event_filters {
      attribute = "bucket"
      value     = var.images_bucket
    }
  }

  depends_on = [google_project_service.apis, google_project_iam_member.gcs_pubsub, google_project_iam_member.fn_roles]
}
