# Artifact Registry: Docker images of the cloud service
resource "google_artifact_registry_repository" "edgelens" {
  location      = var.region
  repository_id = "edgelens"
  format        = "DOCKER"
  description   = "EdgeLens container images"
  depends_on    = [google_project_service.apis]
}
