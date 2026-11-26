# Simulador de dispositivos IoT

O simulador Python publica dados sintéticos em um Mosquitto de demonstração com TLS e uma credencial por dispositivo. Toda mensagem contém `simulated: true`, inclusive status, eventos, heartbeat e LWT. Um exemplo que usa `measurementMode: MEASURED` representa as grandezas que um medidor completo teria produzido em condições simuladas.

## Executar sem broker

Use Python 3.11 ou superior. Instale as dependências do simulador em um ambiente virtual.

```bash
python -m pip install -r simulator/requirements.txt
python -m simulator --scenario school --devices 2 --interval 5 --seed 17 --steps 8 --dry-run
```

O modo offline gera JSON Lines em `stdout`. Cada linha contém o tópico, o payload e os indicadores de queda ou reinício daquele passo. Com a mesma configuração, ordem dos dispositivos, semente, data de início e intervalo, os payloads do modelo e os identificadores de mensagem são reproduzíveis. O início offline padrão é 23 de novembro de 2026 às 10h UTC. Use `--start` para alterar essa data.

## Publicar na infraestrutura de demonstração

Crie um `.env.demo` a partir de `.env.example`, gere valores próprios para `POSTGRES_PASSWORD` e `AUTH_SIGNING_KEY` e configure estas variáveis no arquivo.

```dotenv
WEB_PORT=18085
MAILPIT_PORT=18025
MQTT_PORT=18885
MQTT_BIND_ADDRESS=127.0.0.1
MQTT_PUBLIC_HOST=localhost
MQTT_TLS_DIR=./.mqtt-demo/tls
MQTT_INGEST_MODE=DEMO
```

Crie os certificados de demonstração e inicie a pilha com um nome de projeto reservado a ela. Dessa forma, o PostgreSQL, o broker, os volumes, as credenciais e as portas ficam separados da instalação que recebe dados medidos.

```bash
python infrastructure/mosquitto/generate_dev_tls.py --directory .mqtt-demo/tls
docker compose --env-file .env.demo -p eletromonitor-demo -f docker-compose.yml -f docker-compose.mail.yml -f docker-compose.mqtt.yml up --build --wait
```

Abra a interface na porta `18085` e confirme a conta no Mailpit da porta `18025`. Crie uma organização de demonstração. Se precisar vincular os dispositivos a um ambiente, crie a instalação e anote seu UUID. O provisionador usa o UUID da organização que aparece na URL da interface, pede a senha no terminal e salva apenas as credenciais necessárias ao MQTT. `--installation` aceita o UUID de uma instalação ativa da mesma organização.

```bash
python -m simulator.provision --organization UUID_DA_ORGANIZACAO --email CONTA_DE_DEMONSTRACAO --devices 20
python -m simulator --scenario school --devices 20 --interval 5 --broker localhost --seed 17
```

O manifesto padrão é `.mqtt-demo/devices.json`. Ele contém senhas e fica no diretório ignorado pelo Git. Também é possível montar um manifesto JSON com uma lista de objetos contendo `topicPrefix`, `username`, `clientId` e `password` devolvidos pela API ao emitir cada credencial. Em caso de provisionamento parcial, o arquivo preserva as credenciais já gravadas. Para um novo lote, use outro `--prefix` e outro `--output`.

Use `--steps` para encerrar depois de um número de rodadas e `--speed` para acelerar a publicação. Por exemplo, `--interval 60 --speed 12` avança um minuto simulado a cada cinco segundos reais. Para reproduzir datas específicas, forneça `--start` com fuso horário. A conexão e suas transições de status continuam usando a hora real. Veja todas as opções com `python -m simulator --help`.

## Editar cenários

Os presets `school`, `laboratory` e `industrial` cobrem salas de aula, laboratórios e linhas de produção. Copie e edite um arquivo para criar outro cenário e passe o caminho em `--scenario`. [Arquivos de cenário](../simulator/scenarios)

| Campo | Comportamento |
| --- | --- |
| `timezone`, `weekdays`, `hours`, `breaks` | Fuso IANA, dias de segunda-feira (`0`) a domingo (`6`), expediente e intervalos no formato `HH:MM`. Use `24:00` para o fim do dia. |
| `voltage`, `frequency` | Tensão RMS nominal em V e frequência nominal em Hz. O modelo inclui variação a cada leitura. |
| `equipment` | Perfis atribuídos aos dispositivos na ordem do manifesto. A lista de equipamentos se repete quando há mais dispositivos que perfis. `kind` e `area` são rótulos. `watts`, `standby` e `powerFactor` descrevem o consumo. |
| `dutyCycle`, `continuous`, `breakActive`, `forgotten` | Probabilidade de funcionamento quando habilitado, operação contínua, funcionamento nos intervalos e probabilidade diária de ficar ligado após o expediente. |
| `faults` | Aceita `duplicate`, `delay`, `disconnect`, `sensor`, `reboot` e `spike`. Cada regra informa `every` e `offset` em passos. A regra aplica `(passo + 3 × índice) mod every = offset`, começando no passo 1 e com índice de dispositivo começando em 0. |

Para `delay`, `disconnect` e `sensor`, `duration` define a duração em passos. Uma duplicata preserva o ID e o payload. Uma leitura atrasada mantém o horário original. Uma falha elétrica omite as grandezas afetadas e preserva os sinais ambientais. A queda interrompe a conexão TCP e o broker publica o LWT. O reinício zera o contador de energia e a duração desde a inicialização.

O modelo integra a potência ativa pelo método trapezoidal e varia temperatura, umidade, corrente, frequência, intensidade do sinal e indício de movimento. Aparelhos industriais seguem um modelo elétrico equivalente monofásico. A indicação de movimento é uma variável do cenário e não mede ocupação real. O buffer MQTT é local e limitado. Uma execução finita pode terminar antes de liberar leituras atrasadas ou antes de reconectar. Para consultar as leituras persistidas ao acelerar o relógio, escolha `--start` de modo que o cenário permaneça dentro da janela aceita pela ingestão. [API de histórico e presença](api/telemetry.md)

## Verificar

```bash
python -m pip install -r simulator/requirements-dev.txt
python -m ruff check simulator tests/integration/simulator_flow.py
python -m pytest -q simulator/tests
python tests/integration/mqtt_contract_checks.py
```

O CI usa Mosquitto real e verifica os payloads recebidos por um observador de teste, incluindo QoS 1, publicação de LWT, reconexão, atraso, duplicação, falha e reinicialização. [Workflow de verificação](../.github/workflows/ci.yml)
