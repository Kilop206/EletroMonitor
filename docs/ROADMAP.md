# Roadmap do EletroMonitor

O primeiro ciclo entrega um fluxo vertical pelo perfil de demonstração. A sequência mínima é M00–M11, mais os recortes CSV de M15 e de tarifa variável de M07. Finalizações de infraestrutura, relatórios avançados e integrações seguem após a aceitação desse fluxo. Em cada etapa, registre as verificações realizadas e as limitações que permanecem.

## Critérios para encerrar uma milestone

Cada item de entrega deve ter ao menos um meio de verificação. Antes de mudar o estado de uma milestone, execute lint, build, testes relevantes, análise de dependências e Gitleaks sobre os componentes afetados. Quando a etapa muda o Compose, valide a configuração e verifique a saúde dos serviços com o daemon ativo. Registre bloqueios, atualize os ADRs, a documentação e o roadmap, e resuma a entrega. Testes com fixtures sintéticas usam banco descartável ou o perfil de demonstração.

## Matriz de aceitação do MVP

| Critérios | Milestones | Evidência esperada |
| --- | --- | --- |
| 1. Infraestrutura por Compose | M01, M04 | Ambiente sobe do zero e apresenta serviços saudáveis |
| 2–3. Organização, escola, salas e equipamentos | M02–M03 | Playwright percorre o cadastro e teste de API verifica isolamento |
| 4–5. Telemetria simulada e histórico | M04–M06 | Cenário MQTT reproduzível, leituras armazenadas e consulta consistente após duplicação |
| 6. Dashboard em tempo real | M08–M09 | Navegador recebe leitura e exibe a origem sem recarga manual |
| 7–8. Desperdício fora do horário e alerta | M10–M11 | Sessão fora do expediente gera ocorrência e alerta deduplicados |
| 9. Consumo e custos | M07 | Casos de referência conferem kWh, cobertura e custo variável |
| 10. Relatório de eficiência | M15 | Exportação CSV com período, origem, cobertura e custo variável |
| 11–12. Testes e demonstração sem hardware | M01, M05, M15, M19 | CI e walkthrough verificam o mesmo cenário completo com manifesto descartável |

### M00 — Repository Audit

**Estado** Entregue. **Dependências** Nenhuma.

- Inventariar o código, a configuração, as ferramentas e a disponibilidade do remoto.
- Registrar a linha de base e riscos, aprovar os ADRs iniciais e decompor o roteiro por dependência.
- Verificar caminhos internos, numeração das etapas, cobertura dos critérios do MVP e ausência de segredos nos arquivos de auditoria.

Evidências em [auditoria inicial](architecture/repository-audit.md), [ADR 0001](adr/0001-modular-monolith.md) e [ADR 0002](adr/0002-telemetry-consistency.md).

### M01 — Project Foundation

**Estado** Entregue com verificação local. **Dependências** M00. **Objetivo** Ter um repositório executável e verificável.

- Inicializar Angular e Spring Boot com componentes e testes de saúde mínimos, comandos locais, versões fixadas e lockfiles.
- Configurar Compose com API, web e PostgreSQL, healthchecks, portas locais e variáveis de ambiente. Integrar o broker em M04 e os extras em M18.
- Adicionar workflows para build, lint, testes, análise de segredos e verificação inicial de dependências. Documentar setup, contribuição, segurança e licença.
- Verificar instalação limpa, healthchecks no Compose, compilação e comportamento da interface quando a API estiver indisponível.

Em 2026-11-26, `npm ci`, ESLint, os três testes web, o build Angular e `mvn clean verify` com dois testes JUnit passaram. O Compose construiu as imagens e iniciou PostgreSQL, Spring Boot e Nginx. O navegador confirmou a transição disponível → indisponível → disponível pelo botão de nova consulta, com respostas HTTP 200 → 503 → 200 após parada e retorno do banco isolado. Gitleaks passou e Trivy não encontrou vulnerabilidades altas ou críticas nos manifests. `npm audit` registrou 16 ocorrências moderadas na cadeia de dependências de desenvolvimento do Angular CLI, ausentes da imagem que serve a interface. O workflow está configurado e sua primeira execução no GitHub depende do envio do código ao remoto.

Guias em [README](../README.md), [arquitetura da base](architecture/overview.md) e [CI](../.github/workflows/ci.yml).

### M02 — Authentication and Organizations

**Estado** Entregue com verificação local. **Dependências** M01. **Objetivo** Autorizar usuários e gerenciar organizações isoladas.

- Migrar usuários, organizações, vínculos, papéis e auditoria com Flyway. Definir matriz dos sete papéis e bootstrap seguro do administrador global.
- Implementar cadastro, login JWT de vida curta, renovação com rotação, revogação e recuperação de senha com token de uso único.
- Criar gestão de organizações e membros, validação, limitação de tentativas e telas de cadastro, login, recuperação, administração e perfil.
- Testar token inválido, revogação, recuperação, autorização por papel, consulta e escrita com IDs de outra organização.

Decisões em [ADR 0003](adr/0003-identity-and-tenancy.md), contrato em [API de identidade](api/identity.md) e execução em [Criar contas e organizações](../README.md#criar-contas-e-organizações).

Passaram os quatro testes JUnit, três testes Node, ESLint e os builds da API e do Angular. O Compose executou a migração Flyway e o teste integrado com PostgreSQL e SMTP local verificou uso único dos links, recuperação, rotação e revogação de sessão, papéis, isolamento e auditoria. O navegador confirmou cadastro por e-mail, criação e edição de organização, restauração da sessão após recarregar e proteção da administração global. Gitleaks e o gate de severidade alta/crítica do Trivy passaram. A auditoria npm manteve 16 ocorrências moderadas no conjunto de dependências de desenvolvimento da CLI. O cenário integrado também passou na [primeira execução do GitHub Actions](https://github.com/Kilop206/EletroMonitor/actions/runs/45809114491).

### M03 — Energy Infrastructure

**Estado** Entregue com verificação local. **Dependências** M02. **Objetivo** Descrever hierarquias e alvos de medição.

- Modelar unidade, edifício, andar, ambiente, circuito e equipamento com integridade entre organizações, área, ocupação agregada, capacidade e unidades explícitas.
- Criar CRUD e associação das entidades, histórico auditável, regras de arquivamento e horários recorrentes com fuso IANA e exceções.
- Implementar telas de unidades, ambientes e equipamentos. Testar criação de uma escola, vínculos inválidos, hierarquia incorreta, histórico e horário que atravessa a meia-noite.

Decisões em [ADR 0004](adr/0004-installation-hierarchy.md), endpoints em [API de instalações](api/installations.md) e uso em [Cadastrar instalações](../README.md#cadastrar-instalações).

Sete testes JUnit, três testes Node, ESLint e builds locais passaram. A integração com PostgreSQL verificou a rejeição de referências a outra organização, papéis, histórico, conflitos de edição, herança de agenda, exceções e arquivamento. O Playwright criou uma organização e percorreu a hierarquia de uma escola até a luminária, verificou o horário herdado e restaurou o equipamento arquivado. A atualização de V1 para V2 também preservou uma organização e uma sessão criadas com a imagem da M02.

Gitleaks e o gate de severidade alta/crítica do Trivy passaram. O npm manteve 16 ocorrências moderadas nas dependências de desenvolvimento do Angular CLI, que não são distribuídas na imagem web. A suíte de integração e o cenário Playwright estão no [workflow](../.github/workflows/ci.yml).

### M04 — MQTT Infrastructure

**Estado** Entregue com verificação local. **Dependências** M02–M03. **Objetivo** Provisionar dispositivos e conectar o broker com segurança.

- Versionar esquemas JSON e fixtures para `telemetry`, `status`, `events`, `config` e `heartbeat`, validando envelope, campos opcionais e unidades.
- Configurar Mosquitto com TLS, credenciais por dispositivo, ACL por organização, tópicos e sentido, QoS 1 para telemetria e LWT para presença. Documentar publicação e retenção por tópico.
- Implementar cadastro e gestão de dispositivos, associação com a instalação, rotação e revogação. Testar TLS, permissões de publicação/assinatura e rejeição de identidade cruzada.

Em 2026-11-26, a pilha Compose iniciou do zero e os testes de integração confirmaram TLS, rejeição de clientes anônimos e identidades incorretas, isolamento por tópico, QoS 1, LWT, estado da conexão, rotação e revogação. Também foi testada a retomada da emissão de credenciais após parar e religar o broker. Os testes dos contratos e os dois fluxos Playwright passaram. Trivy não encontrou vulnerabilidades altas ou críticas nos manifests verificados.

Decisões em [ADR 0005](adr/0005-mqtt-device-access.md), detalhes em [Protocolo MQTT](api/mqtt.md) e execução em [Ativar MQTT e cadastrar dispositivos](../README.md#ativar-mqtt-e-cadastrar-dispositivos).

### M05 — Device Simulator

**Estado** Entregue com verificação local. **Dependências** M04. **Objetivo** Reproduzir o fluxo IoT isolado, sem hardware.

- Entregar CLI Python/Paho com configuração JSON, catálogo de equipamentos e cenários com semente, relógio e intervalos controláveis.
- Implementar escola, laboratório e cenário industrial com expediente, intervalos, finais de semana, standby, picos, temperatura e esquecimentos.
- Injetar duplicação, atraso, queda, reinício e falha de sensor. Testar reprodutibilidade, contratos MQTT, LWT e falhas por conexão de integração.
- Documentar provisionamento e inicialização do perfil exclusivo de demonstração, com marcação de toda amostra simulada.

Em 2026-11-26, Ruff, oito casos Pytest, quatro testes de contratos e a integração via API REST e MQTT com TLS passaram. Um observador MQTT confirmou QoS 1, LWT, reconexão, atraso de leituras, identificação de duplicatas, falha de sensor e zeragem do contador após reinício. Uma segunda execução cadastrou e conectou 20 dispositivos a uma escola de demonstração. Trivy não encontrou vulnerabilidades altas ou críticas nas dependências Python resolvidas.

O simulador utiliza cenários em JSON e mantém as leituras não confirmadas em memória durante a execução. A persistência e a deduplicação na API entram na M06. [Guia do simulador](simulator.md) · [ADR 0006](adr/0006-isolated-device-simulation.md)

### M06 — Telemetry Ingestion

**Estado** Entregue com verificação local. **Dependências** M04 e M05 para aceitação. **Objetivo** Tornar as leituras consultáveis com consistência.

- Implementar ingestão assinante, autenticação do dispositivo provisionado, validação de contrato, limites de payload, relógio, deduplicação transacional e confirmação manual.
- Persistir leituras e presença no PostgreSQL com índices compostos, consultas paginadas, retenção configurável e distinção entre timestamp do evento e de recepção.
- Cobrir rejeição de simulação em produção, reinício, ausência, mensagens concorrentes, atraso, resposta após commit, falhas de armazenamento e reentrega.

Em 2026-11-26, a migração Flyway V4 foi testada com PostgreSQL e Mosquitto reais. A suíte confirmou a validação do contrato, a separação de origem, a proteção entre organizações, a paginação com horários iguais, a preservação de leituras atrasadas e a presença após LWT. Um bloqueio temporário no PostgreSQL confirmou a reentrega de uma mensagem QoS 1 com uma única amostra persistida. A tarefa de expiração removeu payloads vencidos e preservou o recibo ainda dentro da janela de deduplicação. O simulador publicou dados consultáveis pela API de demonstração.

A ingestão tem uma sessão por broker e usa PostgreSQL como fonte do histórico. A projeção InfluxDB permanece na M18. [API e política de retenção](api/telemetry.md) · [ADR 0002](adr/0002-telemetry-consistency.md)

### M07 — Energy Calculation Engine

**Estado** Entregue com verificação local. **Dependências** M03, M06. **Objetivo** Calcular grandezas, energia e custo variável rastreáveis.

- Derivar potência aparente em VA, ativa em W apenas com base física suficiente e reativa em var conforme semântica do sensor. Preservar valores medidos, ausências, hipóteses e origem.
- Calcular kWh por diferença de contador válido ou integração de potência ativa por intervalo, com limites de lacuna, reinício, ordenação, deduplicação e métricas de cobertura.
- Selecionar medidores de referência para não somar cargas sobrepostas. Agregar por fuso e período e aplicar tarifa kWh versionada em decimal. Custo variável aparece com sua base de cálculo.
- Testar janelas incompletas, mudança de tarifa, contador reiniciado, intervalo irregular, corrente isolada e total de equipamentos sob um circuito medido.

Em 2026-11-26, a integração MQTT e PostgreSQL confirmou 0,24 kWh a partir do contador e R$ 0,246 com duas tarifas vigentes no mesmo período. A consulta agregada selecionou o medidor do circuito e a consulta individual preservou a estimativa do equipamento com suas hipóteses. Os testes unitários cobriram lacunas, reinícios, exportação, mudança de instalação e transições de fuso. Testes passaram em produção e demonstração, e a migração V4 para V5 preservou o histórico anterior.

O resumo considera os medidores designados na configuração atual e apresenta a cobertura observada. A M13 amplia o modelo tarifário e a M18 prevê agregações persistidas. [API de energia](api/energy.md) · [ADR 0007](adr/0007-energy-calculation.md)

### M08 — Dashboard

**Estado** Entregue com verificação local. **Dependências** M03, M06–M07. **Objetivo** Tornar os dados consultáveis e exportáveis na web.

- Criar landing page, navegação autenticada, configurações de tema e idioma pt-BR/en-US, teclado, layout responsivo, carregamento, erro e ausência de dados.
- Expor indicadores instantâneos e por período, custos, presença e origem de medição. Conectar economia, CO₂, alertas e progresso à medida que seus módulos estiverem disponíveis.
- Entregar ECharts para séries de consumo e grandezas, desagregações por ambiente, equipamento e horário, comparação, mapa de calor, demanda e custos. Compartilhar filtros, unidades, fuso e exportação com a API.
- Testar filtros e os dados exportados em cenário controlado, contraste, teclado e renderização sem dados.

Em 2026-11-26, os três fluxos Playwright passaram. O teste do painel publicou leituras pelo Mosquitto, validou dez análises, comparou períodos, cadastrou tarifa e medidor de referência, conferiu CSV, alternou tema e idioma, percorreu o atalho de teclado e verificou uma falha HTTP com recuperação. O painel foi inspecionado em desktop e celular. As amostras de contraste verificadas ficaram acima de 6,4:1. ESLint, testes Node, Maven e Trivy passaram.

O painel atualiza sob demanda nesta etapa. SSE, alertas, economia, emissões e metas seguem nos módulos do roteiro. A página inicial e o painel têm textos em pt-BR e en-US. [Guia do painel](dashboard.md) · [ADR 0008](adr/0008-dashboard-delivery.md)

### M09 — Real-Time Monitoring

**Estado** Planejada. **Dependências** M06–M08. **Objetivo** Atualizar leituras e presença sem recarga.

- Emitir SSE autorizado por organização após commit. Implementar ressincronização por API, backoff, keepalive, canais limitados e coalescência de atualizações.
- Exibir última leitura, perda de comunicação, estado de conexão e atualizações de consumo. Integrar avisos de Intelligence e alertas quando disponíveis.
- Testar perda e recuperação de conexão, revogação, saturação, dados atrasados e isolamento entre streams.

### M10 — EletroMonitor Intelligence

**Estado** Planejada. **Dependências** M03, M06–M07. **Objetivo** Detectar desperdício com evidência interpretável.

- Priorizar consumo fora do expediente, incluindo calendário, fuso, limiar, duração, amostras e fechamento de episódio. Calcular energia e custo potencialmente desperdiçados.
- Adicionar regras para madrugada, standby, baixa ocupação aparente, consumo elevado, pico, mudança de baseline, baixo FP, falta de comunicação e anomalia de sensor.
- Exibir evidências, equipamento quando conhecido, duração, confiança, metodologia e recomendações. Tratar ausência de movimento como indício condicionado à qualidade do sensor.
- Testar limiares, variação temporal, falta de ocupação, amostra fora de ordem e falsos positivos. Métodos opcionais de previsão só entram com dados e métricas de avaliação.

### M11 — Alerts and Notifications

**Estado** Planejada. **Dependências** M09–M10. **Objetivo** Transformar ocorrências em alertas acionáveis.

- Criar regras configuráveis, alertas internos e estados aberto, reconhecido, resolvido, reincidente e falso positivo. Usar chave estável, silêncio e trilha auditável.
- Entregar UI e stream de alertas. Integrar condições financeiras e de metas a M12–M13.
- Entregar e-mail e webhook com assinatura, retry limitado e proteção de destino contra SSRF. Testar transições, deduplicação, silêncio, falhas de entrega e permissões.

### M12 — Sustainability

**Estado** Planejada. **Dependências** M07, M10. **Objetivo** Quantificar progresso, recomendações e impacto ambiental.

- Modelar fatores de emissão versionados com fonte, baseline, metas mensais/anuais e metas por ambiente. Calcular emissões estimadas e evitadas, consumo evitado e indicadores normalizados por área, ocupação e horas.
- Criar campanhas, desafios, conquistas e histórico. Comparar grupos compatíveis, exibindo critérios e excluindo dados com cobertura insuficiente.
- Conectar recomendações à evidência, estimativa, investimento, retorno, impacto e prioridade, indicando campos desconhecidos.
- Testar mudança de fator, baseline, lacunas e comparabilidade de instalações.

### M13 — Tariffs and Financial Analysis

**Estado** Planejada. **Dependências** M07. **Objetivo** Modelar estimativas de fatura e projeções.

- Estender o cadastro versionado a ponta/fora de ponta, bandeiras, tributos, encargos, custos fixos e tarifas diferenciadas com datas de vigência.
- Exibir decomposição, estimativa variável e estimativa de fatura com hipóteses, projeções e limites financeiros configuráveis.
- Testar vigências sobrepostas, mudança de janela, fuso, base de tributo e arredondamento.

### M14 — Energy Simulator

**Estado** Planejada. **Dependências** M07 para metodologia, M13 para tarifa carregada da instalação. **Objetivo** Testar cenários de eficiência sem escrever telemetria.

- Criar formulário de quantidade, potência, horas, dias, tarifa, redução e investimento. Implementar cenários de substituição, redução de uso, automação e geração solar com hipóteses explícitas.
- Calcular baseline, projeção, economia e payback, indicando retorno indeterminado quando não houver economia positiva. Identificar estimativas na tela e exportação.
- Testar limites, unidades, redução nula, investimento zero e separação de resultados medidos.

### M15 — Reporting

**Estado** Planejada. **Dependências** MVP CSV após M07–M08. Relatórios de desperdício, sustentabilidade e fatura após M10, M12–M13.

- Entregar primeiro relatório CSV de eficiência com filtros de período, unidade, ambiente e equipamento, cobertura, origem e critérios de cálculo.
- Adicionar intervalos diários, semanais, mensais e anuais e relatórios de energia, sustentabilidade e desperdício em PDF, XLSX e JSON.
- Testar tipos de conteúdo, limites, autorização, proteção contra fórmulas em planilhas, localização, proveniência e exportação dos resultados filtrados.
- Finalizar demonstração de ponta a ponta com Playwright e roteiro manual verificável.

### M16 — ESP32 Firmware

**Estado** Planejada. **Dependências** M04; M06 para aceitação com API. **Objetivo** Capturar e transmitir leituras com recuperação.

- Criar alvos ESP32 e ESP32-C3 com driver simulado e drivers independentes para SCT-013, PZEM-004T, HC-SR501 e BME280. Documentar capacidades, calibração e compatibilidade por placa.
- Implementar Wi-Fi, TLS MQTT, sincronização de relógio, LWT, identidade provisionada, watchdog, buffer limitado, reconexão, logs e intervalo configurável.
- Adicionar OTA autenticada com verificação de integridade/assinatura e procedimento de recuperação, além de baixo consumo quando compatível com taxas de amostragem e presença.
- Verificar compilação de ambos os alvos, testes Unity, retransmissão de IDs, falhas de sensores e calibração em bancada segura.

### M17 — Physical Prototype

**Estado** Planejada. **Dependências** M16. **Objetivo** Documentar e verificar instalação segura.

- Documentar componentes, isolamento, montagem de baixa tensão e procedimento de calibração. Reservar conexões de rede elétrica a profissionais qualificados.
- Planejar piloto Escola Sustentável com orçamento identificado como estimativa, baseline, grupo ou período comparável, metas, normalização e critérios de avaliação.
- Verificar medidas de referência, tolerâncias, falhas e resultados observados. Registre como pendente qualquer ensaio que exija hardware ou acesso físico indisponível.

### M18 — Observability and Optimization

**Estado** Planejada. **Dependências** M06–M09. **Objetivo** Medir desempenho e ativar perfil completo.

- Acrescentar métricas Prometheus, painéis Grafana e OpenTelemetry com amostragem; definir healthchecks, limites de CPU/RAM e alarmes sem identificadores pessoais.
- Adicionar projeção InfluxDB com outbox, agregação, retenção, compactação, reconciliação e testes de recuperação. Incluir página de integrações e Node-RED por perfil opcional.
- Configurar ingestão em lotes quando justificada, transmissão adaptativa e dimensionamento. Adicionar benchmarks k6 e medir CPU, RAM, disco e rede em cenários repetíveis, com metodologia e ambiente registrados.
- Comparar perfis e medir impacto de atraso e falha. Apresentar uso computacional em suas unidades, sem convertê-lo em consumo elétrico sem medição física.

### M19 — Security and Quality Assurance

**Estado** Planejada. **Dependências** Fluxo MVP para execução inicial; M12–M18 para validação completa. **Objetivo** Verificar os limites de segurança e qualidade.

- Revisar RBAC, isolamento, SQL e XSS, CSP/CORS, logs, retenção, minimização de dados, tokens, credenciais de dispositivos, backup e restauração.
- Executar JUnit, Testcontainers, Playwright, Pytest, Unity e k6 conforme os componentes. Exercitar reinício, tráfego abusivo, indisponibilidade e migrações.
- Completar verificação de dependências, Gitleaks, CodeQL, SBOM, builds Docker e firmware em CI. Corrigir regressões encontradas e publicar evidência dos gates disponíveis.

### M20 — Production Release

**Estado** Planejada. **Dependências** M19 e validações de M17–M18. **Objetivo** Produzir release estável, versionada e reproduzível.

- Finalizar documentação de arquitetura, entidades, implantação, sequência e comunicação IoT em Mermaid, OpenAPI, MQTT, operação, políticas e troubleshooting. Disponibilizar documentação e central de ajuda na interface.
- Automatizar geração de imagens, artefatos e releases na publicação de tags, com versão e SBOM. Testar upgrade, rollback e restauração em homologação.
- Verificar checklist funcional do MVP, limites de operação e demonstração sem hardware antes de publicar. Registrar status de implantação e resultados físicos apenas quando observados.
