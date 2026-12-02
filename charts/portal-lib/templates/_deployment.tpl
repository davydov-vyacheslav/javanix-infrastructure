{{/*
  portal-lib.deployment: dict "context" <root .> [ "env" <yaml list> ] [ "volumes" <yaml list> ]
                              [ "volumeMounts" <yaml list> ] [ "podAnnotations" <map> ]
*/}}
{{- define "portal-lib.deployment" -}}
{{- $ctx := .context -}}
{{- $v := $ctx.Values -}}
{{- $probePath := required "probes.path is required" $v.probes.path -}}
{{- $probePort := $v.probes.port | default "http" -}}
{{- $port := $v.containerPort | default 8080 -}}
{{- $user := $v.runAsUser | default 10001 -}}
{{- $startup := mergeOverwrite (dict "periodSeconds" 3 "failureThreshold" 40) ($v.probes.startup | default dict) -}}
{{- $readiness := mergeOverwrite (dict "periodSeconds" 10) ($v.probes.readiness | default dict) -}}
{{- $liveness := mergeOverwrite (dict "periodSeconds" 20 "failureThreshold" 3) ($v.probes.liveness | default dict) -}}
{{- /* a probe may set its own path; the rest of its map is passed through */ -}}
{{- $startupPath := $startup.path | default $probePath -}}
{{- $readinessPath := $readiness.path | default $probePath -}}
{{- $livenessPath := $liveness.path | default $probePath -}}
{{- $_ := unset $startup "path" -}}
{{- $_ := unset $readiness "path" -}}
{{- $_ := unset $liveness "path" -}}
apiVersion: apps/v1
kind: Deployment
metadata:
  name: {{ include "portal-lib.name" $ctx }}
  labels:
    {{- include "portal-lib.labels" $ctx | nindent 4 }}
spec:
  replicas: {{ $v.replicaCount | default 1 }}
  {{- with $v.strategy }}
  strategy:
    {{- toYaml . | nindent 4 }}
  {{- end }}
  selector:
    matchLabels:
      {{- include "portal-lib.selectorLabels" $ctx | nindent 6 }}
  template:
    metadata:
      labels:
        {{- include "portal-lib.selectorLabels" $ctx | nindent 8 }}
      {{- with .podAnnotations }}
      annotations:
        {{- toYaml . | nindent 8 }}
      {{- end }}
    spec:
      automountServiceAccountToken: false
      terminationGracePeriodSeconds: 30
      securityContext:
        runAsNonRoot: true
        runAsUser: {{ $user }}
        runAsGroup: {{ $user }}
        fsGroup: {{ $user }}
        seccompProfile:
          type: RuntimeDefault
      containers:
        - name: {{ $ctx.Chart.Name }}
          image: "{{ $v.image.repository }}:{{ $v.image.tag | default $ctx.Chart.AppVersion }}"
          imagePullPolicy: {{ $v.image.pullPolicy | default "IfNotPresent" }}
          ports:
            - name: http
              containerPort: {{ $port }}
            {{- range $v.extraPorts }}
            - name: {{ .name }}
              containerPort: {{ .port }}
            {{- end }}
          {{- with .env }}
          env:
            {{- . | nindent 12 }}
          {{- end }}
          startupProbe:
            httpGet:
              path: {{ $startupPath }}
              port: {{ $probePort }}
            {{- toYaml $startup | nindent 12 }}
          readinessProbe:
            httpGet:
              path: {{ $readinessPath }}
              port: {{ $probePort }}
            {{- toYaml $readiness | nindent 12 }}
          livenessProbe:
            httpGet:
              path: {{ $livenessPath }}
              port: {{ $probePort }}
            {{- toYaml $liveness | nindent 12 }}
          lifecycle:
            preStop:
              sleep:
                seconds: {{ $v.shutdownDelaySeconds | default 5 }}
          {{- with $v.resources }}
          resources:
            {{- toYaml . | nindent 12 }}
          {{- end }}
          securityContext:
            allowPrivilegeEscalation: false
            readOnlyRootFilesystem: true
            capabilities:
              drop: [ALL]
          volumeMounts:
            - name: tmp
              mountPath: /tmp
            {{- with .volumeMounts }}
            {{- . | nindent 12 }}
            {{- end }}
      volumes:
        - name: tmp
          emptyDir:
            sizeLimit: {{ $v.tmpSize | default "64Mi" }}
        {{- with .volumes }}
        {{- . | nindent 8 }}
        {{- end }}
{{- end }}
