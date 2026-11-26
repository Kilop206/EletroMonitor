# Ingestão, histórico e presença

Com a sobreposição MQTT habilitada, a API assina `telemetry`, `status`, `events` e `heartbeat` nos tópicos v1. Cada entrega QoS 1 passa pelo contrato JSON, pela conferência de dispositivo e organização no catálogo e pela política de origem. O dispositivo precisa ter credencial ativa. O perfil `PRODUCTION` aceita somente `simulated: false`. Configure `MQTT_INGEST_MODE=DEMO` na pilha isolada para aceitar somente `simulated: true`. [Contrato de comunicação](mqtt.md) · [Pilha de demonstração](../simulator.md)

O PostgreSQL grava mensagem e recibo de deduplicação na mesma transação. O recibo identifica organização, dispositivo e `messageId` em todos os canais. Repetir a mensagem preserva a primeira versão armazenada. O histórico registra hora do evento, hora de recepção, origem e instalação vinculada no momento da ingestão. O servidor aceita eventos de até sete dias atrás ou até dois minutos no futuro. Um LWT pode ter sido preparado há mais de sete dias e marca a queda no instante em que a API o recebe.

A confirmação MQTT ocorre após o commit ou quando a mensagem é rejeitada por uma condição permanente. Em um erro transitório de persistência, a conexão é reaberta sem confirmar a entrega. Mantenha uma instância de ingestão por broker com este Compose. A capacidade de reentrega depende de a sessão já ter sido criada, de seu prazo de 24 horas e da fila configurada no Mosquitto. A configuração inicial guarda até 100 mensagens em fila por cliente. A ingestão ignora replays retidos quando assina, e processa status entregues durante a assinatura.

## Consultar pelo REST

Use o JWT da sessão no cabeçalho `Authorization`. Os dois endpoints verificam a associação à organização. O UUID em `{id}` é o identificador do cadastro do dispositivo.

| Operação | Resposta |
| --- | --- |
| `GET /api/organizations/{organizationId}/devices/{id}/telemetry` | Página com `items` e `nextCursor`. Cada item contém `messageId`, `eventAt`, `receivedAt`, `installationId`, `simulated` e `payload`. |
| `GET /api/organizations/{organizationId}/devices/{id}/presence` | Estado `ONLINE`, `OFFLINE` ou `UNKNOWN`, origem simulada e datas da última alteração registrada e do último contato. |

Para o histórico, informe `from` e `to` com fuso em ISO 8601. O início é inclusivo, o fim é exclusivo e a janela máxima é de 31 dias. O canal padrão é `telemetry`. Use `channel=status`, `events` ou `heartbeat` para consultar outro canal. O limite de 50 itens pode ser configurado de 1 a 100. Passe o `nextCursor` em `before` para buscar a próxima página com o mesmo período e canal. A ordenação decrescente por horário do evento e identificador mantém a paginação estável quando duas amostras têm o mesmo horário.

Por exemplo, a consulta abaixo busca as leituras do dia 26 no horário de São Paulo.

```text
GET /api/organizations/{organizationId}/devices/{id}/telemetry?from=2026-11-26T00:00:00-03:00&to=2026-11-27T00:00:00-03:00&limit=50
```

A presença registra `stateReceivedAt`, `lastContactAt` e `lastContactEventAt`. Leituras atrasadas podem entrar no histórico sem renovar o contato. Apenas eventos dos últimos dois minutos e até quinze segundos no futuro renovam a presença. Um LWT ou encerramento válido marca o dispositivo como desconectado. Cinco minutos sem novo contato também produzem `OFFLINE`. O endpoint `/connection` continua consultando a conexão TCP naquele instante no broker.

## Retenção

Configure `TELEMETRY_RETENTION_DAYS` entre 1 e 3650 dias. O padrão é 90 dias a partir da recepção. Uma tarefa por minuto remove registros expirados em lotes de até dez mil. O recibo de deduplicação permanece por mais sete dias e só é removido após o payload. A tabela de presença mantém um estado atual por dispositivo e origem. A projeção para InfluxDB e a compactação de agregados seguem na M18. [Roadmap](../ROADMAP.md)
