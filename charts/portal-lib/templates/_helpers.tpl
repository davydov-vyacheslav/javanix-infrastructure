{{/* Name of every object of an app: the release name. Call with the root context. */}}
{{- define "portal-lib.name" -}}
{{- .Release.Name -}}
{{- end }}

{{- define "portal-lib.selectorLabels" -}}
app.kubernetes.io/name: {{ .Chart.Name }}
app.kubernetes.io/instance: {{ .Release.Name }}
{{- end }}

{{- define "portal-lib.labels" -}}
{{ include "portal-lib.selectorLabels" . }}
app.kubernetes.io/version: {{ .Chart.AppVersion | quote }}
app.kubernetes.io/managed-by: {{ .Release.Service }}
{{- end }}
