# Local GitOps environment:
#   kind cluster  ->  Argo CD (Helm)  ->  root "app of apps"  ->  deploy/argocd/apps/*
# Terraform owns the platform (cluster, Argo CD, namespace, secret); Argo CD owns the workloads,
# which it keeps in sync with this Git repository.

resource "kind_cluster" "this" {
  name           = var.cluster_name
  node_image     = "kindest/node:${var.kubernetes_version}"
  wait_for_ready = true

  kind_config {
    kind        = "Cluster"
    api_version = "kind.x-k8s.io/v1alpha4"

    node {
      role = "control-plane"

      # NodePorts of the service (see values-local.yaml) exposed on the host.
      extra_port_mappings {
        container_port = 30080
        host_port      = 8080
      }
      extra_port_mappings {
        container_port = 30090
        host_port      = 9090
      }
    }
  }
}

provider "kubernetes" {
  host                   = kind_cluster.this.endpoint
  client_certificate     = kind_cluster.this.client_certificate
  client_key             = kind_cluster.this.client_key
  cluster_ca_certificate = kind_cluster.this.cluster_ca_certificate
}

provider "helm" {
  kubernetes {
    host                   = kind_cluster.this.endpoint
    client_certificate     = kind_cluster.this.client_certificate
    client_key             = kind_cluster.this.client_key
    cluster_ca_certificate = kind_cluster.this.cluster_ca_certificate
  }
}

# --- Application image ------------------------------------------------------------------------

resource "null_resource" "app_image" {
  count = var.build_image ? 1 : 0

  triggers = {
    cluster_id = kind_cluster.this.id
  }

  provisioner "local-exec" {
    working_dir = "${path.module}/../../.."
    command     = "docker build -t online-charging-service:local . && kind load docker-image online-charging-service:local --name ${kind_cluster.this.name}"
  }
}

# --- Namespace and secrets --------------------------------------------------------------------

resource "kubernetes_namespace" "app" {
  metadata {
    name = var.app_namespace
  }
}

resource "random_password" "db" {
  length  = 24
  special = false
}

# Secrets stay out of Git: Terraform generates the DB password and Argo CD only references it.
resource "kubernetes_secret" "db" {
  metadata {
    name      = "charging-db"
    namespace = kubernetes_namespace.app.metadata[0].name
  }

  data = {
    DB_PASSWORD = random_password.db.result
  }
}

# --- Argo CD ----------------------------------------------------------------------------------

resource "helm_release" "argocd" {
  name             = "argocd"
  repository       = "https://argoproj.github.io/argo-helm"
  chart            = "argo-cd"
  version          = var.argocd_chart_version
  namespace        = "argocd"
  create_namespace = true
  wait             = true
  timeout          = 600

  values = [yamlencode({
    configs = {
      params = {
        # TLS is terminated by `kubectl port-forward` locally.
        "server.insecure" = true
      }
    }
    dex = { enabled = false }
  })]
}

# Root Application ("app of apps"): everything under deploy/argocd/apps is managed from Git.
resource "helm_release" "root_app" {
  name       = "argocd-root"
  repository = "https://argoproj.github.io/argo-helm"
  chart      = "argocd-apps"
  version    = var.argocd_apps_chart_version
  namespace  = helm_release.argocd.namespace

  values = [yamlencode({
    applications = {
      root = {
        namespace = helm_release.argocd.namespace
        project   = "default"
        source = {
          repoURL        = var.repo_url
          targetRevision = var.git_revision
          path           = "deploy/argocd/apps"
        }
        destination = {
          server    = "https://kubernetes.default.svc"
          namespace = helm_release.argocd.namespace
        }
        syncPolicy = {
          automated = {
            prune    = true
            selfHeal = true
          }
        }
      }
    }
  })]

  depends_on = [kubernetes_secret.db, null_resource.app_image]
}
