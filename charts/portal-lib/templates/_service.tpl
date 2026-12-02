{{/* portal-lib.service: call with the root context. */}}
{{- define "portal-lib.service" -}}
apiVersion: v1
kind: Service
metadata:
  name: {{ include "portal-lib.name" . }}
  labels:
    {{- include "portal-lib.labels" . | nindent 4 }}
spec:
  selector:
    {{- include "portal-lib.selectorLabels" . | nindent 4 }}
  ports:
    - name: http
      port: {{ (.Values.service | default dict).port | default 80 }}
      targetPort: http
    {{- range .Values.extraPorts }}
    {{- if not .internal }}
    - name: {{ .name }}
      port: {{ .port }}
      targetPort: {{ .name }}
    {{- end }}
    {{- end }}
{{- end }}
