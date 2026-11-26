# ADR 0002 — Consistência e origem das medições

**Estado** Aceita em 2026-11-26. Ingestão PostgreSQL implementada na M06. Motor de cálculo, atualização SSE e projeção InfluxDB seguem o roteiro.

## Decisão

Um dispositivo provisionado tem identidade por organização. O broker restringe permissões ao prefixo exato e ao sentido de cada tópico. O consumidor valida o contrato versionado, compara o identificador do payload com o tópico e resolve organização, dispositivo e modo de simulação pelo cadastro. QoS 1 exige consumidor idempotente.

No perfil mínimo, ingestão registra leitura, chave única `(organization_id, device_id, message_id)` e estado de presença em uma transação PostgreSQL. A confirmação MQTT ocorre após a persistência ou rejeição definitiva. Eventos de interface e alertas saem depois do commit. O identificador permanece na janela de deduplicação mesmo quando amostras são compactadas. Use hora do evento para análises e hora de recepção para presença. Uma leitura antiga pode completar o histórico sem substituir a última leitura ou o último contato conhecido.

O consumidor assina com uma conta de leitura separada e usa uma sessão MQTT 5 persistente com validade de 24 horas. O processamento mantém uma entrega em trânsito por consumidor. Em falha de persistência, o consumidor encerra a conexão e retoma a sessão para reprocessar o que ficou sem confirmação. O recibo de deduplicação permanece por sete dias além da retenção do payload. O modo de ingestão é configurado por ambiente, e a API filtra histórico e presença pela mesma origem. [Política de ingestão](../api/telemetry.md)

No perfil completo, adicionar projeção assíncrona para InfluxDB reconciliável com a origem. A outbox no PostgreSQL e uma chave de ponto estável tornam o retry idempotente. A API mantém filtragem por organização e origem em ambos os perfis. A expiração no PostgreSQL precisa aguardar a confirmação da projeção quando ela é obrigatória e preservar agregados e trilha de auditoria conforme a política de retenção.

## Fluxo principal

```mermaid
sequenceDiagram
    participant D as ESP32 ou simulador
    participant B as Mosquitto
    participant A as API Spring Boot
    participant P as PostgreSQL
    participant I as InfluxDB no perfil completo
    participant W as Web Angular
    D->>B: Telemetria MQTT QoS 1
    B->>A: Entrega de telemetria
    A->>P: Validação e persistência idempotente
    P-->>A: Commit
    A-->>B: Confirmação de processamento
    A-->>W: Atualização SSE autorizada
    opt Perfil completo
        A->>I: Projeção a partir da outbox
    end
```

## Consequências

A análise conhece lacunas, cobertura, captura simulada e hipóteses de sensores que medem apenas corrente. A integração usa potência ativa e intervalos válidos. Totais são revisáveis dentro da janela de atraso e devem ser marcados como parciais se faltarem amostras. Tanto o cálculo financeiro quanto as emissões referenciam a versão vigente dos fatores e tarifas na hora medida.
