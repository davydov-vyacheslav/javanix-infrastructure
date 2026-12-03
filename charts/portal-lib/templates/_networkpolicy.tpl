{{/*
  portal-lib.networkpolicy: call with the root context. Renders nothing unless networkPolicy.enabled.
  Selecting the pods with ingress rules denies everything those rules do not allow; egress stays open and kubelet
  probes come from the node, which is not filtered.
    networkPolicy.ingressControllerNamespaceLabels  labels of the ingress controller's namespace (default kube-system)
                                                    that may reach the app port
    networkPolicy.appClientsNamespaceLabels         optional: that namespace's pods may also reach the app port (the IdP's
                                                    server-side clients: token and JWKS calls from other apps)
    networkPolicy.monitoringNamespaceLabels         optional: that namespace may reach the extraPorts (management port)
  extraPorts are never reachable through the ingress controller.
*/}}
{{- define "portal-lib.networkpolicy" -}}
{{- $np := .Values.networkPolicy | default dict -}}
{{- if $np.enabled -}}
apiVersion: networking.k8s.io/v1
kind: NetworkPolicy
metadata:
  name: {{ include "portal-lib.name" . }}
  labels:
    {{- include "portal-lib.labels" . | nindent 4 }}
spec:
  podSelector:
    matchLabels:
      {{- include "portal-lib.selectorLabels" . | nindent 6 }}
  policyTypes: [Ingress]
  ingress:
    - from:
        - namespaceSelector:
            matchLabels:
              {{- toYaml ($np.ingressControllerNamespaceLabels | default (dict "kubernetes.io/metadata.name" "kube-system")) | nindent 14 }}
      ports:
        - port: {{ .Values.containerPort | default 8080 }}
    {{- if $np.appClientsNamespaceLabels }}
    - from:
        - namespaceSelector:
            matchLabels:
              {{- toYaml $np.appClientsNamespaceLabels | nindent 14 }}
      ports:
        - port: {{ .Values.containerPort | default 8080 }}
    {{- end }}
    {{- if and $np.monitoringNamespaceLabels .Values.extraPorts }}
    - from:
        - namespaceSelector:
            matchLabels:
              {{- toYaml $np.monitoringNamespaceLabels | nindent 14 }}
      ports:
        {{- range .Values.extraPorts }}
        - port: {{ .port }}
        {{- end }}
    {{- end }}
{{- end }}
{{- end }}
