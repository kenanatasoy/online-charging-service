variable "cluster_name" {
  description = "Name of the local kind cluster."
  type        = string
  default     = "charging"
}

variable "kubernetes_version" {
  description = "kindest/node image tag (Kubernetes version of the cluster)."
  type        = string
  default     = "v1.31.2"
}

variable "repo_url" {
  description = "Git repository Argo CD syncs from (GitOps source of truth)."
  type        = string
  default     = "https://github.com/kenanatasoy/online-charging-service.git"
}

variable "git_revision" {
  description = "Branch, tag or commit Argo CD tracks."
  type        = string
  default     = "main"
}

variable "argocd_chart_version" {
  description = "Version of the argo-cd Helm chart."
  type        = string
  default     = "10.20.10"
}

variable "argocd_apps_chart_version" {
  description = "Version of the argocd-apps Helm chart (used to create the root Application)."
  type        = string
  default     = "2.0.9"
}

variable "build_image" {
  description = "Build the service image with Docker and load it into kind (requires the docker and kind CLIs)."
  type        = bool
  default     = true
}

variable "app_namespace" {
  description = "Namespace the service and its dependencies run in."
  type        = string
  default     = "charging"
}
