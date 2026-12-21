output "kubeconfig_context" {
  description = "kubectl context of the cluster."
  value       = "kind-${kind_cluster.this.name}"
}

output "rest_api" {
  description = "REST API of the service (NodePort mapped to the host)."
  value       = "http://localhost:8080/api/v1/sessions"
}

output "grpc_endpoint" {
  description = "gRPC endpoint (plaintext), e.g. grpcurl -plaintext localhost:9090 list"
  value       = "localhost:9090"
}

output "argocd_ui" {
  description = "How to open the Argo CD UI."
  value       = "kubectl -n argocd port-forward svc/argocd-server 8081:80, then http://localhost:8081 (user: admin, password: kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' | base64 -d)"
}
