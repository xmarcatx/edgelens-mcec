# Firebase Security Rules for the direct Mobile -> Firebase path
resource "google_firebaserules_ruleset" "firestore" {
  source {
    files {
      name    = "firestore.rules"
      content = file("${path.module}/../../firebase/firestore.rules")
    }
  }
  depends_on = [google_project_service.apis, google_firestore_database.default]
}

resource "google_firebaserules_release" "firestore" {
  name         = "cloud.firestore"
  ruleset_name = google_firebaserules_ruleset.firestore.name
}

resource "google_firebaserules_ruleset" "storage" {
  source {
    files {
      name    = "storage.rules"
      content = file("${path.module}/../../firebase/storage.rules")
    }
  }
  depends_on = [google_project_service.apis]
}

resource "google_firebaserules_release" "storage" {
  name         = "firebase.storage/${var.images_bucket}"
  ruleset_name = google_firebaserules_ruleset.storage.name
}
