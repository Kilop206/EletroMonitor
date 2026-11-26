# M00 — Auditoria inicial

Auditoria iniciada em 26 de novembro de 2026, no Windows 11. O diretório de trabalho continha apenas `.git`, com `main` ainda sem commit. `git ls-files`, `git show-ref` e a busca de arquivos ocultos fora de `.git` retornaram vazios. O Graphify encontrou zero arquivos analisáveis. O conector GitHub confirmou tamanho zero e nenhuma branch em `Kilop206/EletroMonitor`. A consulta direta por Git falhou no proxy local.

Durante a auditoria, surgiu `AGENTS.md` com as diretrizes do projeto. O arquivo foi preservado e não altera o inventário inicial de código. A disponibilidade do daemon Docker foi resolvida na M01, conforme as evidências no [roadmap](../ROADMAP.md#m01--project-foundation).

| Área | Situação na abertura | Consequência |
| --- | --- | --- |
| Aplicações, firmware e simulador | Nenhum código ou dependência declarada | Não há comportamento existente a migrar ou preservar |
| Persistência, infraestrutura e operações | Nenhum manifesto, configuração, schema ou migração | Definir perfis locais e produtivos antes de persistir dados |
| Qualidade | Nenhum comando de build, lint ou teste e nenhum workflow | A primeira entrega de código deve estabelecer comandos reproduzíveis e gates |
| Segurança | Gitleaks 8.30.0 executado sobre zero bytes | Resultado serve como linha de base do diretório vazio |
| Licenciamento e documentação | Nenhum arquivo de projeto | Criar licença permissiva, guia de contribuição e pontos de entrada |

## Ambiente observado

| Ferramenta | Verificação |
| --- | --- |
| Git 2.56.0, Node 24.11.1, npm 11.20.0 | Executáveis responderam |
| Java Temurin 17.0.10 | Executável respondeu. O CI deve usar o patch de segurança vigente da linha 17 |
| Maven | O `mvn` do `PATH` falhou na resolução do classpath. A distribuição 3.9.16 no cache do Maven Wrapper respondeu com Java 17 |
| Docker 29.1.3 e Compose 2.40.3 | Clientes responderam. O daemon Linux estava inacessível e o Docker Desktop não reportou atividade |
| Python 3.14.3 | Executável respondeu. PlatformIO não estava instalado nesse interpretador |

## Riscos para o primeiro fluxo utilizável

- **Isolamento organizacional e de demonstração.** Toda leitura terá organização e dispositivo autenticados. A demonstração exige armazenamento e broker próprios, além de marcação na origem e nas exportações. Os testes devem negar acesso cruzado já nos primeiros módulos.
- **Confiabilidade de ingestão.** MQTT com QoS 1 pode entregar repetidamente. Persista a chave de deduplicação junto à leitura e emita eventos depois do commit. Leituras atrasadas, reinicializações e interrupções precisam de testes explícitos.
- **Agregações energéticas.** Dispositivos em circuitos e equipamentos descendentes podem medir a mesma carga. Defina quais medidores contribuem para cada total, a cobertura temporal e a proveniência de toda estimativa. Reserve valores monetários em decimal.
- **Segurança física.** O MVP é verificável sem hardware. A validação presencial usa baixa tensão segura ou instalação profissional com equipamento apropriado, conforme [M17](../ROADMAP.md#m17--physical-prototype).
- **Custo operacional.** A linha de base usa uma implantação de aplicação e PostgreSQL. A adoção do InfluxDB e a retenção precisam de testes de recuperação e benchmarks. Redis fica condicionado a uma necessidade medida.

As decisões iniciais estão em [ADR 0001](../adr/0001-modular-monolith.md) e [ADR 0002](../adr/0002-telemetry-consistency.md). Os critérios de entrega estão no [roadmap](../ROADMAP.md).
