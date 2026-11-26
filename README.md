# EletroMonitor

Plataforma open-source para monitoramento do consumo elétrico e identificação de desperdícios em escolas, residências, empresas e outras instalações.

O repositório inclui a base Angular e Spring Boot, autenticação por e-mail, gestão de organizações e instalações e provisionamento de dispositivos MQTT. O [roadmap](docs/ROADMAP.md) acompanha os módulos e os critérios do MVP. A [auditoria inicial](docs/architecture/repository-audit.md) registra a situação do repositório antes das primeiras alterações.

## Iniciar com Docker Compose

1. Instale Docker com Compose v2 e verifique se `docker info` consegue acessar o daemon.
2. Copie `.env.example` para `.env`. Preencha `POSTGRES_PASSWORD` com uma senha aleatória e `AUTH_SIGNING_KEY` com pelo menos 32 bytes aleatórios em Base64, por exemplo `openssl rand -base64 32`. Defina `WEB_PORT` se a porta 8080 já estiver em uso.
3. Execute `docker compose up --build --wait` na raiz. A primeira execução precisa acessar os registros de imagens e dependências públicas.
4. Abra `http://127.0.0.1:8080` (ou a porta configurada). A página consulta `GET /api/health` sob a mesma origem e mostra a disponibilidade da API, incluindo a conectividade ao banco. O botão **Verificar novamente** repete a consulta.

`docker compose ps` apresenta a saúde dos serviços. Use `docker compose logs api database web` para investigar falhas e `docker compose down` para parar o ambiente. O banco persiste no volume `database`. API e banco são acessíveis pelo proxy e pela rede do Compose, respectivamente.

## Criar contas e organizações

Para desenvolvimento, suba uma pilha isolada com SMTP local. Use a mesma lista de opções `-p` e `-f` para parar ou consultar essa pilha.

```bash
docker compose -p eletromonitor-identity-dev -f docker-compose.yml -f docker-compose.mail.yml up --build --wait
```

Abra **Criar conta**, informe um endereço de teste e consulte a caixa em `http://127.0.0.1:8025`. Siga o link, cadastre a senha e entre para criar sua organização. A caixa local também recebe os links de recuperação e descarta as mensagens ao remover o contêiner. Use `MAILPIT_PORT` para escolher outra porta para a caixa e `WEB_PORT` para a interface. A sobreposição de desenvolvimento gera links para o loopback e usa cookie local sem TLS.

Para configurar um SMTP real, use `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS` e `AUTH_MAIL_FROM` no ambiente da API. Ajuste `PUBLIC_URL` à origem pública HTTPS e use cookies seguros. Para inicializar o primeiro administrador global, defina `AUTH_BOOTSTRAP_EMAIL` e `AUTH_BOOTSTRAP_PASSWORD` (16–128 caracteres) antes de iniciar a API. Após o bootstrap, retire a senha do ambiente. O bootstrap cria uma conta global uma única vez e preserva as contas preexistentes.

Administradores gerenciam os vínculos na página da organização. O identificador da conta que recebe o papel está em **Perfil**. A [referência da API](docs/api/identity.md) descreve os endpoints, papéis e códigos de resposta.

## Cadastrar instalações

Abra **Instalações** na página de uma organização. Em **Nova unidade**, selecione a categoria apropriada, como **Escola**. Cadastre os níveis seguintes em **Nova instalação associada**. Administradores e gestores de energia podem informar capacidade, área, ocupação estimada, horários semanais e exceções por data. Use **Verificar funcionamento** para consultar a rotina de um instante no fuso da organização e **Carregar histórico** para ver as alterações daquele cadastro. [Referência da API de instalações](docs/api/installations.md)

## Ativar MQTT e cadastrar dispositivos

Para desenvolvimento local, gere um certificado de 30 dias para `broker`, `localhost` e `127.0.0.1`. O Python usa o executável `openssl` presente no `PATH`. A pilha usa o `.env` com as credenciais de PostgreSQL e assinatura JWT descritas acima.

```bash
python infrastructure/mosquitto/generate_dev_tls.py
docker compose -p eletromonitor-mqtt-dev -f docker-compose.yml -f docker-compose.mail.yml -f docker-compose.mqtt.yml up --build --wait
```

Na página da organização, abra **Dispositivos IoT**, cadastre um ID, vincule uma instalação e selecione **Emitir credencial**. Configure a conexão no dispositivo com os dados retornados e a CA pública em `.mqtt-local/ca.crt`. A porta MQTT padrão é 8883 no loopback. Use `MQTT_PORT` para escolher outra porta e `MQTT_PUBLIC_HOST` para indicar o nome que o dispositivo deve usar. O nome informado deve constar no certificado apresentado pelo broker. [Protocolo MQTT e API de dispositivos](docs/api/mqtt.md)

Para outro ambiente, `MQTT_TLS_DIR` aponta para um diretório protegido com `server.crt`, `server.key`, `ca.crt`, `admin-password` e `ingestion-password`. A API recebe a CA pública e as duas credenciais de serviço. As senhas precisam ser fortes, distintas e legíveis pelo UID `10001` no contêiner. O volume `mqtt-data` preserva autenticação e sessões do broker. Se a instalação já tinha certificados da M04/M05, crie apenas a nova credencial com `python infrastructure/mosquitto/generate_dev_tls.py --add-ingestion-password`. Use `--directory` se o diretório de TLS for personalizado. [Protocolo MQTT e atualização da credencial](docs/api/mqtt.md)

A sobreposição MQTT habilita a ingestão e o histórico no PostgreSQL. A configuração padrão aceita medições com `simulated: false`. A API permite filtrar e paginar leituras, consultar mensagens de estado e acompanhar a última presença observada. [API de histórico e presença](docs/api/telemetry.md)

O módulo de energia calcula consumo em kWh e custo variável por período, dispositivo ou instalação. Cadastre tarifas por vigência e designe medidores de referência para consultar totais por organização sem somar cargas sobrepostas. As respostas incluem cobertura, origem das medições e tarifas aplicadas. [API de energia e custo](docs/api/energy.md)

Na interface de uma organização, abra **Painel energético** para filtrar e comparar períodos, consultar grandezas elétricas, acompanhar a presença dos dispositivos e exportar a análise em CSV. O tema e o idioma podem ser ajustados na própria interface. [Guia do painel](docs/dashboard.md)

## Simular dispositivos em demonstração

O simulador inclui cenários de escola, laboratório e indústria, com horários, consumo em standby, falhas e mensagens marcadas como simuladas. Para gerar exemplos locais, execute `python -m simulator --scenario school --devices 2 --steps 8 --dry-run` após instalar as dependências. A publicação MQTT usa a pilha e as credenciais do ambiente de demonstração. [Instalação e uso do simulador](docs/simulator.md)

## Desenvolvimento fora dos contêineres

Use Java 17, Maven 3.9, Node.js 24 e PostgreSQL 17. Crie um banco local e defina `DATABASE_JDBC_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`, `AUTH_SIGNING_KEY` e `SERVER_PORT=8081` no processo em que a API executará. A URL JDBC inclui o host e o nome do banco, por exemplo `jdbc:postgresql://localhost:5432/eletromonitor`. Para testar links na versão Angular local, configure SMTP e `PUBLIC_URL=http://localhost:4200`. Use `AUTH_SECURE_COOKIES=false` apenas em loopback sem TLS.

```bash
mvn -f apps/api/pom.xml spring-boot:run
```

Em outro terminal, a partir de `apps/web`:

```bash
npm ci
npm start
```

O servidor Angular redireciona `/api/**` de `http://localhost:4200` para a API local na porta 8081.

## Verificações

```bash
mvn -B -f apps/api/pom.xml verify
gitleaks git --no-banner --redact .
```

```bash
cd apps/web
npm ci
npm run lint
npm test
npm run build
```

O [workflow de CI](.github/workflows/ci.yml) também verifica dependências e sobe a pilha Compose para consultar a interface e a API pelo proxy.

Com uma pilha descartável e o Mailpit local, execute `python tests/integration/identity_flow.py`. Os parâmetros `--origin` e `--mailpit` aceitam portas de teste diferentes. O cenário usa endereços `.test` e cria contas e instalações nessa pilha.

Para os testes de navegador, use a pilha MQTT descartável com `AUTH_BOOTSTRAP_EMAIL` e `AUTH_BOOTSTRAP_PASSWORD` configurados. Exporte as mesmas variáveis no processo de testes. A partir de `apps/web`, execute `npm exec -- playwright install chromium` e `npm run test:e2e`. `APP_ORIGIN` escolhe outra porta ou origem de teste, e `PLAYWRIGHT_CHANNEL=chrome` usa uma instalação local do Google Chrome. O workflow do GitHub também roda esses cenários.

Para verificar os contratos e as permissões do broker, instale `tests/integration/requirements-mqtt.txt` em um ambiente virtual Python, rode `python tests/integration/mqtt_contract_checks.py` e acrescente `--mqtt-dir .mqtt-local` ao `identity_flow.py`. Se necessário, ajuste `--mqtt-port` à porta publicada. A integração usa TLS, credenciais descartáveis e mensagens marcadas como simuladas.

## Documentação

- [Roadmap e matriz de aceitação](docs/ROADMAP.md)
- [Arquitetura e ADRs](docs/architecture/overview.md)
- [Como contribuir](CONTRIBUTING.md)
- [Como reportar falhas de segurança](SECURITY.md)
- [Licença MIT](LICENSE)
