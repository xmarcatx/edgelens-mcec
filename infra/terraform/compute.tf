# VM / Container tier: Managed Instance Group of Container-Optimized OS VMs running
# the same cloud image (handles /analyze, the compute-heavy endpoint), CPU autoscaling.

resource "google_compute_instance_template" "worker" {
  name_prefix  = "edgelens-worker-"
  machine_type = var.machine_type
  tags         = ["edgelens-worker"]

  disk {
    source_image = "cos-cloud/cos-stable"
    auto_delete  = true
    boot         = true
    disk_size_gb = 20
  }

  network_interface {
    network = "default"
    access_config {} # ephemeral public IP to pull the image
  }

  service_account {
    email  = google_service_account.vm.email
    scopes = ["cloud-platform"]
  }

  metadata = {
    startup-script = replace(<<-EOT
      #!/bin/bash
      export HOME=/tmp/edgelens && mkdir -p $HOME
      docker-credential-gcr configure-docker --registries=${var.region}-docker.pkg.dev
      docker rm -f edgelens || true
      docker run -d --restart=always --name edgelens -p 80:8080 \
        -e REPOSITORY=gcp -e GCS_BUCKET=${var.images_bucket} \
        -e AUTH_MODE=${var.auth_mode} -e EDGE_SHARED_KEY='${var.edge_shared_key}' \
        -e GOOGLE_CLOUD_PROJECT=${var.project_id} \
        ${var.cloud_image}
    EOT
    , "\r", "")
  }

  lifecycle { create_before_destroy = true }
  depends_on = [google_project_service.apis]
}

resource "google_compute_health_check" "http" {
  name                = "edgelens-health"
  check_interval_sec  = 10
  timeout_sec         = 5
  healthy_threshold   = 2
  unhealthy_threshold = 3
  http_health_check {
    port         = 80
    request_path = "/health"
  }
}

resource "google_compute_region_instance_group_manager" "workers" {
  name               = "edgelens-workers"
  region             = var.region
  base_instance_name = "edgelens-worker"

  version {
    instance_template = google_compute_instance_template.worker.id
  }

  named_port {
    name = "http"
    port = 80
  }

  auto_healing_policies {
    health_check      = google_compute_health_check.http.id
    initial_delay_sec = 180
  }
}

resource "google_compute_region_autoscaler" "workers" {
  name   = "edgelens-autoscaler"
  region = var.region
  target = google_compute_region_instance_group_manager.workers.id

  autoscaling_policy {
    min_replicas    = var.mig_min_replicas
    max_replicas    = var.mig_max_replicas
    cooldown_period = 90
    cpu_utilization {
      target = 0.6
    }
  }
}

# Health checks and the load balancer reach the VMs from these Google ranges
resource "google_compute_firewall" "lb_to_workers" {
  name          = "edgelens-allow-lb"
  network       = "default"
  source_ranges = ["130.211.0.0/22", "35.191.0.0/16"]
  target_tags   = ["edgelens-worker"]
  allow {
    protocol = "tcp"
    ports    = ["80"]
  }
}
