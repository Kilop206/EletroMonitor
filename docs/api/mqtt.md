# Protocolo MQTT v1

Cada dispositivo recebe um usuário, uma senha e um `clientId` exclusivos para a instalação da plataforma. A conexão usa TLS 1.2 ou superior e valida o nome do broker contra o certificado. Os testes usam MQTT 5 para observar códigos de rejeição e entrega do broker. O prefixo de tópicos é `eletromonitor/v1/{organizationId}/{deviceId}`. O primeiro identificador é o UUID canônico da organização. O segundo contém até 48 letras maiúsculas, números, hífen ou sublinhado e começa com uma letra ou número.

| Tópico após o prefixo | Fluxo | QoS | Retenção |
| --- | --- | --- | --- |
| `telemetry` | Dispositivo → plataforma | 1 | Não |
| `status` | Dispositivo → plataforma | 1 | Sim |
| `events` | Dispositivo → plataforma | 1 | Não |
| `heartbeat` | Dispositivo → plataforma | 1 | Não |
| `config` | Serviço autorizado → dispositivo | 1 | Conforme a configuração publicada |

Configure o LWT antes de conectar, em `status`, com `state: OFFLINE`, `reason: CONNECTION_LOST`, QoS 1 e retenção. Após conectar, publique `ONLINE` com motivo `CONNECTED`. No encerramento voluntário, publique `OFFLINE` com motivo `SHUTDOWN` antes de desconectar. O timestamp do LWT representa a criação da mensagem, que pode anteceder a perda de conexão. Use o instante de recepção para indicar quando a queda foi observada. Preserve o `messageId` ao retransmitir a mesma leitura por QoS ou reconexão. A identificação de duplicatas pelo consumidor M06 usa organização, dispositivo e mensagem.

Os [esquemas JSON Schema 2020-12](../../packages/mqtt-contracts/v1) e as [mensagens de teste simuladas](../../packages/mqtt-contracts/examples/messages.v1.json) descrevem os cinco payloads. `schemaVersion`, `messageId`, `deviceId` e `timestamp` fazem parte de todo envelope. Os dados têm até 16 KiB em JSON UTF-8. `MEASURED` identifica medidas do hardware. `ESTIMATED` carrega hipóteses explícitas de tensão nominal e fator de potência. Tensão e corrente são RMS. `activePower` é W, `apparentPower` é VA e `energyTotalKwh` é um contador acumulado de energia importada. Movimento é apenas uma observação, e amostras de testes incluem `simulated: true`.

Use a CLI de validação para verificar um arquivo antes de publicar em um ambiente de teste, passando tópico completo e caminho JSON. A ferramenta e a API carregam os mesmos esquemas locais. O broker controla conexão e acesso aos tópicos. [CLI de validação](../../packages/mqtt-contracts/validate.py) · [Ingestão e histórico](telemetry.md)

A API provisiona a conta interna `eletromonitor-ingestion-v1` com a senha de `ingestion-password`. A conta assina e recebe os quatro tópicos de dados. A credencial administrativa continua responsável pelo provisionamento e pela gestão das contas. Se for preciso rotacionar uma senha de serviço, atualize a respectiva conta no Mosquitto antes de reiniciar a API com o novo arquivo. [Procedimento do Dynamic Security](https://mosquitto.org/documentation/dynamic-security/)

## API de dispositivos

Os endpoints usam `/api/organizations/{organizationId}/devices` e o JWT da sessão web no cabeçalho `Authorization`. Administradores, gestores de energia e técnicos podem cadastrar, atualizar e operar credenciais. Outros membros da organização podem consultar o catálogo e a conexão.

| Método e caminho relativo | Entrada e comportamento |
| --- | --- |
| `GET /` | Catálogo paginado por `offset` e `limit`, sem senhas |
| `GET /settings` | Disponibilidade do módulo MQTT e permissão para gerenciar |
| `GET /installation-options?search=…` | Até 50 instalações ativas da organização compatíveis com a busca |
| `POST /` | `deviceId`, `name`, `installationId` opcional. Cria cadastro pendente |
| `GET /{id}` | Cadastro e versão atual |
| `PUT /{id}` | `version`, `name`, `installationId`. Use `null` para desvincular |
| `POST /{id}/credentials` | `version`. Emite ou rotaciona e retorna os dados de conexão com `Cache-Control: no-store` |
| `DELETE /{id}/credentials?version=…` | Revoga no broker e registra a confirmação |
| `GET /{id}/connection` | Estado da conexão naquele instante, obtido do Mosquitto |

Uma instalação vinculada a um dispositivo precisa ser desvinculada antes de poder ser arquivada. A API retorna `404` para referências de outra organização e `409` para versão antiga ou ID já cadastrado. Se o broker não confirmar uma alteração iniciada, consulte o cadastro e repita a operação a partir de sua versão atual. O estado `RECONCILIATION_REQUIRED` indica que não foi possível confirmar a transição.
