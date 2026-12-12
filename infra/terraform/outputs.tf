output "load_balancer_ip" {
  value = google_compute_global_address.lb.address
}

output "cloud_url" {
  description = "Put this in the app Settings (Cloud URL) and in the edge CLOUD_URL"
  value       = "http://${google_compute_global_address.lb.address}/"
}

output "cloud_run_url" {
  value = google_cloud_run_v2_service.api.uri
}

output "image_repository" {
  value = "${var.region}-docker.pkg.dev/${var.project_id}/${google_artifact_registry_repository.edgelens.repository_id}"
}
