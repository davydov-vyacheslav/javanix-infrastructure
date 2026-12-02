{{/* portal-lib.ingress: call with the root context. Renders nothing unless ingress.enabled. */}}
{{- define "portal-lib.ingress" -}}
{{- $ing := .Values.ingress | default dict -}}
{{- if $ing.enabled -}}
{{- $tls := $ing.tls | default dict -}}
{{- $host := required "ingress.host is required" $ing.host -}}
{{- $annotations := $ing.annotations | default dict -}}
{{- if $tls.clusterIssuer -}}
{{- $annotations = merge (dict "cert-manager.io/cluster-issuer" $tls.clusterIssuer) $annotations -}}
{{- end -}}
apiVersion: networking.k8s.io/v1
kind: Ingress
metadata:
  name: {{ include "portal-lib.name" . }}
  labels:
    {{- include "portal-lib.labels" . | nindent 4 }}
  {{- with $annotations }}
  annotations:
    {{- toYaml . | nindent 4 }}
  {{- end }}
spec:
  {{- with $ing.className }}
  ingressClassName: {{ . }}
  {{- end }}
  {{- if $tls.enabled }}
  tls:
    - hosts:
        - {{ $host }}
      secretName: {{ required "ingress.tls.secretName is required" $tls.secretName }}
  {{- end }}
  rules:
    - host: {{ $host }}
      http:
        paths:
          - path: /
            pathType: Prefix
            backend:
              service:
                name: {{ include "portal-lib.name" . }}
                port:
                  name: http
{{- end }}
{{- end }}
