# Global external Application Load Balancer (HTTP)
#   /api/*  -> Cloud Run (serverless NEG)
#   others  -> Managed Instance Group (/analyze, /health)

resource "google_compute_global_address" "lb" {
  name = "edgelens-lb-ip"
}

resource "google_compute_backend_service" "workers" {
  name                  = "edgelens-workers-backend"
  protocol              = "HTTP"
  port_name             = "http"
  load_balancing_scheme = "EXTERNAL_MANAGED"
  timeout_sec           = 30
  health_checks         = [google_compute_health_check.http.id]

  backend {
    group           = google_compute_region_instance_group_manager.workers.instance_group
    balancing_mode  = "UTILIZATION"
    capacity_scaler = 1.0
  }
}

resource "google_compute_region_network_endpoint_group" "run" {
  name                  = "edgelens-run-neg"
  region                = var.region
  network_endpoint_type = "SERVERLESS"
  cloud_run {
    service = google_cloud_run_v2_service.api.name
  }
}

resource "google_compute_backend_service" "api" {
  name                  = "edgelens-api-backend"
  load_balancing_scheme = "EXTERNAL_MANAGED"
  backend {
    group = google_compute_region_network_endpoint_group.run.id
  }
}

resource "google_compute_url_map" "lb" {
  name            = "edgelens-url-map"
  default_service = google_compute_backend_service.workers.id

  host_rule {
    hosts        = ["*"]
    path_matcher = "paths"
  }

  path_matcher {
    name            = "paths"
    default_service = google_compute_backend_service.workers.id
    path_rule {
      paths   = ["/api", "/api/*"]
      service = google_compute_backend_service.api.id
    }
  }
}

resource "google_compute_target_http_proxy" "lb" {
  name    = "edgelens-http-proxy"
  url_map = google_compute_url_map.lb.id
}

resource "google_compute_global_forwarding_rule" "http" {
  name                  = "edgelens-http"
  target                = google_compute_target_http_proxy.lb.id
  port_range            = "80"
  ip_address            = google_compute_global_address.lb.address
  load_balancing_scheme = "EXTERNAL_MANAGED"
}
