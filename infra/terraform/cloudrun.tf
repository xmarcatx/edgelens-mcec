# Serverless container: storage & retrieval API (/api/*), autoscaling 0..N
resource "google_cloud_run_v2_service" "api" {
  name                = "edgelens-api"
  location            = var.region
  deletion_protection = false
  # only reachable through the external Application Load Balancer
  ingress = "INGRESS_TRAFFIC_INTERNAL_LOAD_BALANCER"

  template {
    service_account = google_service_account.run.email
    scaling {
      min_instance_count = 0
      max_instance_count = var.run_max_instances
    }
    containers {
      image = var.cloud_image
      ports { container_port = 8080 }
      resources {
        limits = { cpu = "1", memory = "1Gi" }
      }
      env {
        name  = "REPOSITORY"
        value = "gcp"
      }
      env {
        name  = "GCS_BUCKET"
        value = var.images_bucket
      }
      env {
        name  = "AUTH_MODE"
        value = var.auth_mode
      }
      env {
        name  = "EDGE_SHARED_KEY"
        value = var.edge_shared_key
      }
      env {
        name  = "GOOGLE_CLOUD_PROJECT"
        value = var.project_id
      }
    }
  }
  depends_on = [google_project_service.apis]
}

# Public invocation: authentication is done in the app with Firebase ID tokens
resource "google_cloud_run_v2_service_iam_member" "public" {
  name     = google_cloud_run_v2_service.api.name
  location = var.region
  role     = "roles/run.invoker"
  member   = "allUsers"
}
