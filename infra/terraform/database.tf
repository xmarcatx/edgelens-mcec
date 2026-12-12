# Cloud Firestore (Native mode): observations + aggregated stats
resource "google_firestore_database" "default" {
  count       = var.create_firestore ? 1 : 0
  name        = "(default)"
  location_id = var.firestore_location
  type        = "FIRESTORE_NATIVE"
  depends_on  = [google_project_service.apis]
}
