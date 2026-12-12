variable "project_id" {
  description = "GCP project id (the same project used by Firebase)"
  type        = string
}

variable "region" {
  description = "Region for Cloud Run, the VM group, Artifact Registry and the Function"
  type        = string
  default     = "europe-west1"
}

variable "cloud_image" {
  description = "Container image of the cloud service, e.g. europe-west1-docker.pkg.dev/<project>/edgelens/cloud:v1"
  type        = string
}

variable "images_bucket" {
  description = "Default Firebase Storage bucket (e.g. <project>.firebasestorage.app), created from the Firebase console"
  type        = string
}

variable "images_bucket_location" {
  description = "Location of images_bucket, lower case (e.g. europe-west1, us, eu): used as Eventarc trigger region"
  type        = string
  default     = "europe-west1"
}

variable "create_firestore" {
  description = "Create the (default) Firestore database. Set false if you already created it in the Firebase console."
  type        = bool
  default     = true
}

variable "firestore_location" {
  type    = string
  default = "europe-west1"
}

variable "auth_mode" {
  description = "off = trust X-User-Id (demo); firebase = verify Firebase ID tokens"
  type        = string
  default     = "firebase"
}

variable "edge_shared_key" {
  description = "Shared secret used by the edge node when forwarding observations"
  type        = string
  sensitive   = true
}

variable "machine_type" {
  type    = string
  default = "e2-small"
}

variable "mig_min_replicas" {
  type    = number
  default = 1
}

variable "mig_max_replicas" {
  type    = number
  default = 3
}

variable "run_max_instances" {
  type    = number
  default = 5
}
