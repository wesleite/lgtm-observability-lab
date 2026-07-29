# Lab LGTM + Alloy + OpenTelemetry + Java

Stack de observabilidade 100% local, sem custo, usando Docker Compose:

- **L**oki — logs
- **G**rafana — visualização
- **T**empo — traces
- **M**imir — métricas (long-term storage compatível com Prometheus)
- **Alloy** — coletor OpenTelemetry (recebe OTLP e distribui para L/T/M)
- **java-app** — aplicação Spring Boot instrumentada com o OpenTelemetry Java Agent (auto-instrumentação, sem alterar código de negócio)

## Fluxo de dados

```
java-app --(OTLP gRPC :4317)--> alloy --> tempo   (traces)
                                     --> loki    (logs)
                                     --> mimir   (métricas, via remote_write)

grafana --> loki / tempo / mimir (queries, já provisionados como datasources)
```

## Como executar

```bash
cd lgtm-observability-lab
docker compose up --build -d
```

Aguarde todos os containers ficarem saudáveis:

```bash
docker compose ps
```

A aplicação já gera tráfego sozinha: `/api/hello` a cada 5s e `/api/broken` (endpoint propositalmente quebrado, ver abaixo) a cada 20s, via `@Scheduled` em `TrafficGenerator`. Não é necessário chamar nada manualmente. Se quiser gerar uma chamada extra:

```bash
curl http://localhost:8080/api/hello
curl http://localhost:8080/api/broken   # sempre retorna 500 (erro simulado)
```

### Endpoint quebrado (`/api/broken`)

Lança uma `ArithmeticException` → `IllegalStateException` não tratada, para validar a cadeia completa de observabilidade de erro:

- **Log**: linha `ERROR` em `com.example.demo.DemoController` com `trace_id`/`span_id` e stack trace completo.
- **Trace**: span `GET /api/broken` marcado com `status.code = STATUS_CODE_ERROR` no Tempo — buscável via TraceQL `{status=error}`.
- **Métrica HTTP**: `http_server_request_duration_seconds_count{http_response_status_code="500"}` no Mimir.
- **Métrica de span (metrics-generator)**: `traces_spanmetrics_calls_total{status_code="STATUS_CODE_ERROR"}`.
- **Dashboard**: painel "Taxa de erro (%) por rota" passa a mostrar dados reais para `/api/broken`.

## Validando no Grafana

1. Acesse http://localhost:3000 (login anônimo habilitado, sem senha).
2. Datasources **Loki**, **Tempo** e **Prometheus** (apontando para o Mimir) já vêm provisionados.
3. **Dashboard pronto**: pasta **LGTM Lab** → **Demo Java App — Golden Signals, JVM, Logs & Traces** (provisionado automaticamente, ver seção abaixo).
4. **Traces**: Explore → datasource `Tempo` → busque por `service.name = demo-java-app`.
5. **Logs**: Explore → datasource `Loki` → query `{service_name="demo-java-app"}`.
6. **Correlação trace → logs**: dentro de um trace no Tempo, use o botão "Logs for this span" (via `tracesToLogsV2`).
7. **Métricas**: Explore → datasource `Prometheus` → query `traces_spanmetrics_calls_total`, `traces_service_graph_request_total` ou métricas JVM/HTTP expostas pela app.

## Dashboard customizado

Provisionado automaticamente na pasta **LGTM Lab** (`grafana/provisioning/dashboards/demo-java-app-golden-signals.json`), sem precisar importar nada manualmente. Painéis:

| Seção | Painéis | Fonte |
|---|---|---|
| HTTP — Golden Signals | Taxa de requisições, taxa de erro (%), duração p50/p95/p99 por rota | `http_server_request_duration_seconds_*` (métrica OTel semconv exportada pelo app) |
| RED via Tempo | Chamadas por span, latência p95 por span, taxa de chamadas entre serviços (service graph) | `traces_spanmetrics_*` e `traces_service_graph_request_total`, gerados pelo **metrics-generator** do Tempo — sem precisar instrumentar métricas na aplicação |
| JVM | Memória por pool, threads ativas, pausas de GC p95 | `jvm_memory_used_bytes`, `jvm_thread_count`, `jvm_gc_duration_seconds_bucket` |
| Logs & Traces | Logs recentes do app, lista de traces recentes (TraceQL) | Loki e Tempo |

## Metrics-generator do Tempo (RED automático a partir dos traces)

O `tempo/tempo.yaml` habilita o `metrics_generator` com os processadores `service-graphs` e `span-metrics`, que fazem `remote_write` direto para o Mimir (`http://mimir:9009/api/v1/push`). Isso gera automaticamente, para qualquer serviço que mande traces via Alloy — sem precisar instrumentar métricas manualmente:

- `traces_spanmetrics_calls_total` / `traces_spanmetrics_latency_bucket` — RED por span (`service`, `span_name`, `span_kind`, `status_code`).
- `traces_service_graph_request_total` (+ `_client_seconds_*` / `_server_seconds_*`) — RED entre serviços (`client`, `server`), usado pela visão nativa **Service Graph** do Tempo no Explore.

## Componentes e arquivos

| Arquivo | Função |
|---|---|
| `docker-compose.yml` | Orquestra todos os serviços na rede `observability` |
| `alloy/config.alloy` | Pipeline Alloy: recebe OTLP e exporta para Loki/Tempo/Mimir |
| `tempo/tempo.yaml` | Tempo em modo monolítico, storage local em filesystem |
| `loki/loki-config.yaml` | Loki single-binary, storage local em filesystem |
| `mimir/mimir.yaml` | Mimir em modo monolítico, storage local em filesystem |
| `grafana/provisioning/datasources/datasources.yaml` | Datasources Loki/Tempo/Prometheus já configurados com correlação |
| `grafana/provisioning/dashboards/dashboards.yaml` | Provider que carrega dashboards do disco na pasta "LGTM Lab" |
| `grafana/provisioning/dashboards/demo-java-app-golden-signals.json` | Dashboard customizado: Golden Signals HTTP, RED via Tempo, JVM, logs e traces |
| `java-app/` | Spring Boot + OTel Java Agent (auto-instrumentação) |

## Limitações (ambiente de laboratório)

- Todos os backends (Loki, Tempo, Mimir) usam storage em **filesystem local dentro do container**, sem replicação — adequado apenas para teste/demonstração, nunca para produção.
- `multitenancy_enabled: false` no Mimir e `auth_enabled: false` no Loki — sem isolamento multi-tenant.
- Sem TLS entre os componentes (rede interna do Docker Compose).
- Para produção na AWS, a recomendação seria usar Grafana Cloud (LGTM gerenciado) ou Mimir/Loki/Tempo self-hosted em EKS com armazenamento em S3 — fora do escopo deste laboratório local.

## Fontes consultadas (Context7 / documentação oficial)

- Grafana Alloy — `otelcol.receiver.otlp`, `otelcol.exporter.loki`, `otelcol.exporter.prometheus`, `otelcol.exporter.otlp`, guia "OpenTelemetry to LGTM Stack".
- OpenTelemetry Java — configuração do Java Agent via variáveis de ambiente (`OTEL_SERVICE_NAME`, `OTEL_EXPORTER_OTLP_ENDPOINT`, `OTEL_TRACES_EXPORTER`, `OTEL_METRICS_EXPORTER`, `OTEL_LOGS_EXPORTER`).
- Grafana Tempo — configuração mínima monolítica com storage local.
- Grafana Loki — configuração mínima single-binary com storage em filesystem.
- Grafana Mimir — configuração mínima monolítica de demonstração.
- Grafana — provisionamento de datasources (Loki, Tempo, Prometheus) com correlação `tracesToLogsV2` / `derivedFields`.
