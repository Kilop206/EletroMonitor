# API de instalações

Use `/api/organizations/{organizationId}/installations` como base e envie o JWT no cabeçalho `Authorization: Bearer <JWT>`. Membros podem consultar as instalações da organização. `SUPER_ADMIN`, `ORGANIZATION_ADMIN` e `ENERGY_MANAGER` podem também alterar instalações e consultar seu histórico. Uma organização ou instalação fora do escopo retorna `404`.

| Método e caminho relativo | Entrada | Resultado |
| --- | --- | --- |
| `GET /` | `parentId` opcional, `includeArchived`, `limit`, `offset` | Unidades quando `parentId` é omitido, ou filhos diretos do item indicado |
| `POST /` | `type`, `parentId` e `details` | `201` com os detalhes e a versão inicial |
| `GET /{id}` | ID da instalação | `{node, schedule}` |
| `PUT /{id}` | `version` e `details` | Metadados atualizados e nova versão |
| `DELETE /{id}` | `version` na consulta | Instalação arquivada com o mesmo ID |
| `POST /{id}/restore` | `version` na consulta | Instalação restaurada com o mesmo ID |
| `PUT /{id}/schedule` | `version` e `schedule` | Novo horário. Envie `schedule: null` para voltar a herdar |
| `GET /{id}/schedule-status` | `at` opcional em ISO 8601 com offset | Estado `OPEN`, `CLOSED` ou `UNCONFIGURED`, fonte `sourceId`, fuso e instante avaliado |
| `GET /{id}/history` | `limit`, `offset` | Revisões paginadas, com ator, instante, ação e dados anteriores e atuais |

Paginação começa em zero e usa limite padrão 50, com máximo de 100. Cadastros arquivados podem ser consultados diretamente ou incluídos nas listagens com `includeArchived=true`. A API retorna `409` ao editar com uma versão antiga, arquivar uma instalação com filhos ativos ou restaurar uma instalação cujo nível superior ainda está arquivado.

## Hierarquia e metadados

| Tipo de instalação | Nível superior permitido |
| --- | --- |
| `UNIT` | Organização |
| `BUILDING` | Unidade |
| `FLOOR` | Edifício |
| `SPACE` | Edifício ou andar |
| `CIRCUIT` | Ambiente |
| `EQUIPMENT` | Ambiente ou circuito |

`details.name` é obrigatório. `unitKind` é obrigatório somente para `UNIT` e aceita `SCHOOL`, `UNIVERSITY`, `RESIDENTIAL`, `OFFICE`, `COMMERCIAL`, `INDUSTRIAL`, `LABORATORY`, `MIXED` ou `OTHER`. Os campos opcionais `capacityWatts`, `areaM2` e `occupancyCapacity` contêm capacidade elétrica estimada em W, área em m² e ocupação máxima em pessoas. Use `null` para remover um valor opcional durante a edição.

```json
{
  "type": "UNIT",
  "parentId": null,
  "details": {
    "name": "Escola do exemplo",
    "unitKind": "SCHOOL",
    "capacityWatts": null,
    "areaM2": 1240.25,
    "occupancyCapacity": 240
  }
}
```

## Horário de funcionamento

`weekly` aceita horários por dia da semana (`MONDAY` a `SUNDAY`). `exceptions` aceita uma entrada por data ISO. Uma exceção fechada usa `closed: true` e omite a abertura e o fechamento. Uma exceção aberta informa os dois horários. A abertura é inclusiva, o fechamento exclusivo e `00:00–00:00` representa o dia inteiro. A consulta com `at` avalia um instante usando a configuração atual, conforme o [ADR 0004](../adr/0004-installation-hierarchy.md).

```json
{
  "version": 1,
  "schedule": {
    "weekly": [{ "day": "MONDAY", "opensAt": "22:00", "closesAt": "02:00" }],
    "exceptions": [{ "date": "2026-12-08", "closed": true }]
  }
}
```
