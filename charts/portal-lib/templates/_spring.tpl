{{/*
  Convention for Spring Boot apps: non-secret settings are a ConfigMap rendered by the app chart as
  application.yaml (loaded through SPRING_CONFIG_ADDITIONAL_LOCATION=file:/config/); secrets are mounted as files
  named after the Spring property they set and imported with spring.config.import=configtree:/secrets/
  (the ConfigMap sets that import). Never env vars, never values files.
*/}}

{{/* portal-lib.springEnv: the pointer to the mounted config. Concatenate the app's own env after it. */}}
{{- define "portal-lib.springEnv" -}}
- name: SPRING_CONFIG_ADDITIONAL_LOCATION
  value: file:/config/
{{- end }}

{{/* portal-lib.springVolumeMounts: /config and /secrets, read only. */}}
{{- define "portal-lib.springVolumeMounts" -}}
- name: config
  mountPath: /config
  readOnly: true
- name: secrets
  mountPath: /secrets
  readOnly: true
{{- end }}

{{/*
  portal-lib.springVolumes: dict "context" <root .> "secrets" <list of {name: <Secret>, files: <list of [key, path]>}>
  Each file is one Secret key projected under the Spring property name `path`. defaultMode 288 = 0440 (readable
  through fsGroup). The ConfigMap is the one named after the release.
  Example: (dict "name" .Values.database.existingSecret "files" (list (list "username" "spring.datasource.username")))
*/}}
{{- define "portal-lib.springVolumes" -}}
- name: config
  configMap:
    name: {{ include "portal-lib.name" .context }}
- name: secrets
  projected:
    defaultMode: 288
    sources:
      {{- range .secrets }}
      - secret:
          name: {{ .name }}
          items:
            {{- range .files }}
            - {key: {{ index . 0 }}, path: {{ index . 1 }}}
            {{- end }}
      {{- end }}
{{- end }}

{{/*
  portal-lib.springAppEnv (root context): portal-lib.springEnv plus the management port (from the extraPorts entry
  named "management", as MANAGEMENT_SERVER_PORT) and, only when .Values.javaOpts is set, JAVA_TOOL_OPTIONS
  (otherwise the image's own stays in force). Nothing secret. Concatenate more env after it if needed.
*/}}
{{- define "portal-lib.springAppEnv" -}}
{{ include "portal-lib.springEnv" . }}
{{- range .Values.extraPorts }}
{{- if eq .name "management" }}
- name: MANAGEMENT_SERVER_PORT
  value: {{ .port | quote }}
{{- end }}
{{- end }}
{{- with .Values.javaOpts }}
- name: JAVA_TOOL_OPTIONS
  value: {{ . | quote }}
{{- end }}
{{- end }}

{{/*
  portal-lib.springAppVolumes: dict "context" <root .> "prefix" <settings prefix of the app, e.g. "skills">
  portal-lib.springVolumes for the standard app secrets: the database login (.Values.database.existingSecret, keys
  username and password, as spring.datasource.username / password) and the portal IdP client
  (.Values.auth.idp.existingSecret, key client-secret, as <prefix>.auth.idp.client-secret).
*/}}
{{- define "portal-lib.springAppVolumes" -}}
{{- $v := .context.Values -}}
{{ include "portal-lib.springVolumes" (dict "context" .context "secrets" (list
    (dict "name" $v.database.existingSecret
          "files" (list (list "username" "spring.datasource.username") (list "password" "spring.datasource.password")))
    (dict "name" $v.auth.idp.existingSecret
          "files" (list (list "client-secret" (printf "%s.auth.idp.client-secret" .prefix)))))) }}
{{- end }}
