# EletroMonitor

Plataforma open-source para monitoramento do consumo elétrico e identificação de desperdícios em escolas, residências, empresas e outras instalações.

O repositório inclui a base Angular e Spring Boot, autenticação por e-mail e gestão de organizações e instalações. O [roadmap](docs/ROADMAP.md) acompanha os módulos e os critérios do MVP. A [auditoria inicial](docs/architecture/repository-audit.md) registra a situação do repositório antes das primeiras alterações.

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

Para os testes de navegador, use o ambiente descartável com `AUTH_BOOTSTRAP_EMAIL` e `AUTH_BOOTSTRAP_PASSWORD` configurados. Exporte as mesmas variáveis no processo de testes. A partir de `apps/web`, execute `npm exec -- playwright install chromium` e `npm run test:e2e`. `APP_ORIGIN` escolhe outra porta ou origem de teste, e `PLAYWRIGHT_CHANNEL=chrome` usa uma instalação local do Google Chrome. O workflow do GitHub também roda esse cenário.

## Documentação

- [Roadmap e matriz de aceitação](docs/ROADMAP.md)
- [Arquitetura e ADRs](docs/architecture/overview.md)
- [Como contribuir](CONTRIBUTING.md)
- [Como reportar falhas de segurança](SECURITY.md)
- [Licença MIT](LICENSE)
