# Arquitetura

O EletroMonitor usa uma interface Angular e uma API Spring Boot. Nginx serve o conteúdo estático e encaminha `/api/` sob a mesma origem. PostgreSQL fica na rede interna. A porta local publica apenas a interface.

```mermaid
flowchart LR
    Browser[Navegador] -->|HTTP local| Web[Nginx e Angular]
    subgraph Compose[Docker Compose]
        Web -->|/api/health| API[Spring Boot]
        API -->|JDBC e healthcheck| DB[(PostgreSQL)]
        DB --> Volume[(Volume persistente)]
    end
```

O contrato atual é `GET /api/health`, que responde `200` com `{"status":"UP"}` quando saudável ou `503` com `{"status":"DOWN"}` quando indisponível. A API só apresenta o estado geral. O endpoint integra a verificação PostgreSQL na execução com Compose.

O [ADR 0001](../adr/0001-modular-monolith.md) descreve as fronteiras do monólito modular e os perfis previstos. O [ADR 0002](../adr/0002-telemetry-consistency.md) explica a ingestão MQTT e a persistência planejada. O [roadmap](../ROADMAP.md) registra quando essas partes entram no fluxo.
