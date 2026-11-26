# EletroMonitor — Intelligent Energy Monitoring System

## 1. Contextualização

Desenvolva uma plataforma completa, modular, escalável e open-source chamada **EletroMonitor**, destinada ao monitoramento inteligente do consumo de energia elétrica, à identificação de desperdícios e à promoção da sustentabilidade.

O projeto surgiu como uma solução para reduzir o desperdício energético em instituições de ensino, utilizando Internet das Coisas (IoT), sistemas embarcados, análise de dados e automação.

Entretanto, sua arquitetura não deverá ser limitada ao ambiente escolar. O sistema deverá permitir sua futura utilização em:

- Escolas e universidades;
- Residências;
- Escritórios;
- Estabelecimentos comerciais;
- Pequenas e grandes indústrias;
- Laboratórios;
- Edifícios inteligentes.

O objetivo não é simplesmente criar um dashboard demonstrativo, mas desenvolver um sistema funcional de monitoramento energético que possa ser utilizado em situações reais.

## 2. Diretrizes de desenvolvimento

Antes de implementar:

1. Analise completamente o repositório existente.
2. Identifique funcionalidades implementadas, tecnologias utilizadas e problemas arquiteturais.
3. Preserve funcionalidades existentes que estejam corretas.
4. Crie um planejamento dividido em milestones pequenas e independentes.
5. Registre o planejamento em `docs/ROADMAP.md`.
6. Documente decisões arquiteturais relevantes por meio de ADRs.
7. Implemente progressivamente cada milestone.
8. Execute testes, lint, builds e verificações de segurança após cada etapa.

Não implemente funcionalidades apenas visualmente. Todos os botões, configurações, filtros, gráficos e operações deverão possuir comportamento funcional.

Não adicione dados fictícios à aplicação de produção. Dados simulados deverão ser identificados explicitamente e utilizados em um ambiente próprio de demonstração.

## 3. Stack tecnológica

Utilize preferencialmente:

### Front-end

- Angular;
- TypeScript;
- Tailwind CSS;
- Apache ECharts;
- Angular Signals;
- WebSockets ou Server-Sent Events;
- Internacionalização pt-BR e en-US.

### Back-end

- Java;
- Spring Boot;
- Spring Security;
- Spring Data JPA;
- Spring WebSocket;
- Flyway;
- OpenAPI e Swagger;
- JWT para autenticação.

### Armazenamento

- PostgreSQL para dados relacionais;
- InfluxDB para séries temporais;
- Redis apenas quando houver necessidade comprovada de cache ou processamento distribuído.

### Internet das Coisas

- ESP32;
- C++;
- PlatformIO;
- MQTT;
- Eclipse Mosquitto;
- Node-RED para integrações opcionais.

### Infraestrutura

- Docker;
- Docker Compose;
- GitHub Actions;
- Prometheus;
- Grafana;
- OpenTelemetry.

### Simulação

- Python;
- Paho MQTT;
- Pytest.

Utilize versões estáveis e compatíveis das dependências. Evite adicionar tecnologias que aumentem desnecessariamente a complexidade ou o consumo energético da própria plataforma.

## 4. Arquitetura

Utilize inicialmente um monólito modular no back-end, com separação clara de responsabilidades.

Organize o repositório aproximadamente da seguinte forma:

```text
eletromonitor/
├── apps/
│   ├── web/
│   └── api/
├── firmware/
│   ├── esp32/
│   └── libraries/
├── simulator/
├── packages/
│   └── mqtt-contracts/
├── infrastructure/
│   ├── docker/
│   ├── mosquitto/
│   ├── node-red/
│   ├── prometheus/
│   └── grafana/
├── tests/
│   ├── integration/
│   ├── e2e/
│   └── performance/
├── docs/
│   ├── architecture/
│   ├── hardware/
│   ├── api/
│   └── adr/
├── .github/
├── docker-compose.yml
├── .env.example
├── README.md
├── CONTRIBUTING.md
├── SECURITY.md
└── LICENSE
```

Adapte essa estrutura caso já exista uma organização adequada no repositório.

O fluxo principal deverá ser:

```text
Sensores
    ↓
Microcontrolador ESP32
    ↓
Broker MQTT
    ↓
Serviço de ingestão
    ↓
Validação e processamento
    ↓
InfluxDB / PostgreSQL
    ↓
API REST / WebSocket
    ↓
Dashboard EletroMonitor
```

## 5. Gerenciamento de instalações

Permita organizar os locais monitorados hierarquicamente.

Exemplo:

```text
Instituição
└── Unidade
    └── Edifício
        └── Andar
            └── Sala
                └── Circuito
                    └── Equipamento
```

Implemente:

- Cadastro de organizações;
- Cadastro de unidades;
- Cadastro de edifícios;
- Cadastro de ambientes;
- Cadastro de circuitos elétricos;
- Cadastro de equipamentos;
- Associação de dispositivos IoT;
- Capacidade máxima estimada;
- Horários de funcionamento;
- Tarifas energéticas;
- Histórico de alterações.

Permita diferentes tipos de instalações sem depender de terminologia exclusivamente escolar.

## 6. Monitoramento energético

O sistema deverá ser capaz de receber e apresentar, conforme a capacidade dos sensores:

- Tensão elétrica (V);
- Corrente elétrica (A);
- Potência ativa (W);
- Potência aparente (VA);
- Potência reativa (var);
- Energia consumida (kWh);
- Frequência (Hz);
- Fator de potência;
- Temperatura ambiente;
- Umidade;
- Indícios de ocupação;
- Estado dos dispositivos;
- Intensidade do sinal Wi-Fi.

Implemente corretamente as fórmulas elétricas, incluindo:

```text
S = V × I
P = V × I × FP
E = integral de P ao longo do tempo
Custo variável = Energia × Tarifa
```

Considere unidades, intervalos de amostragem, valores ausentes, reinicializações de medidores, duplicação de mensagens e irregularidades nos dados.

Não apresente potência aparente como potência ativa.

Quando o hardware medir apenas corrente, identifique explicitamente o consumo como estimado, registrando as hipóteses utilizadas.

## 7. Dashboard principal

Crie uma interface profissional, responsiva e visualmente consistente.

Apresente:

- Consumo instantâneo;
- Consumo diário;
- Consumo mensal;
- Consumo anual;
- Custo energético estimado;
- Economia financeira;
- Economia energética;
- Emissões estimadas de CO₂ equivalente;
- Dispositivos conectados;
- Dispositivos desconectados;
- Alertas ativos;
- Progresso das metas de sustentabilidade.

Implemente gráficos de:

- Consumo em tempo real;
- Consumo por ambiente;
- Consumo por equipamento;
- Consumo por horário;
- Comparação entre períodos;
- Histórico de tensão;
- Histórico de corrente;
- Histórico de potência;
- Distribuição dos custos;
- Mapa de calor energético;
- Picos de demanda.

Todos os gráficos deverão permitir filtros temporais, seleção de unidades e exportação dos dados.

## 8. Monitoramento em tempo real

Implemente atualização das informações sem necessidade de recarregar a página.

O usuário deverá conseguir:

- Acompanhar alterações de consumo;
- Verificar dispositivos online e offline;
- Identificar quedas de comunicação;
- Receber alertas imediatamente;
- Visualizar a última leitura recebida;
- Identificar ambientes com consumo anormal.

Adicione estratégias de reconexão, controle de frequência de atualizações e gerenciamento de conexões.

## 9. Detecção inteligente de desperdícios

Crie um módulo denominado **EletroMonitor Intelligence**.

Inicialmente, utilize regras determinísticas e métodos estatísticos interpretáveis, evitando dependência de serviços externos de inteligência artificial.

O módulo deverá identificar:

- Consumo fora do horário de funcionamento;
- Equipamentos ligados sem utilização aparente;
- Ambientes aparentemente desocupados com consumo elevado;
- Picos anormais de potência;
- Consumo excessivo durante a madrugada;
- Consumo em standby;
- Aumento inesperado do consumo;
- Fator de potência abaixo do limite configurado;
- Dispositivos que deixaram de transmitir;
- Leituras inconsistentes;
- Possíveis falhas de sensores.

Para cada desperdício identificado, apresente:

- Ambiente;
- Equipamento relacionado, quando conhecido;
- Horário;
- Duração;
- Energia potencialmente desperdiçada;
- Custo estimado;
- Evidências;
- Nível de confiança;
- Recomendação de ação.

Não trate ausência de movimento como confirmação absoluta de que um ambiente está vazio.

Posteriormente, implemente métodos opcionais de detecção de anomalias, previsão de consumo e identificação de padrões, desde que sejam avaliados com métricas adequadas.

## 10. Recomendações de sustentabilidade

Desenvolva um sistema de recomendações personalizadas.

Exemplos:

- Desligar equipamentos fora do expediente;
- Substituir lâmpadas ineficientes;
- Reduzir consumo em horários de pico;
- Revisar configurações de climatização;
- Investigar equipamentos com consumo anormal;
- Aproveitar a iluminação natural;
- Reduzir o consumo em standby.

Cada recomendação deverá apresentar, quando houver dados suficientes:

- Economia energética potencial;
- Economia financeira;
- Investimento necessário;
- Prazo estimado de retorno;
- Impacto ambiental;
- Prioridade;
- Metodologia do cálculo.

## 11. Metas e campanhas

Crie um módulo voltado à sustentabilidade institucional.

Implemente:

- Metas de redução de consumo;
- Metas por ambiente;
- Metas mensais e anuais;
- Campanhas de conscientização;
- Desafios entre turmas ou setores;
- Indicadores de progresso;
- Histórico de resultados;
- Conquistas institucionais;
- Ranking de eficiência energética.

As comparações deverão considerar diferenças de ocupação, horários, área física e equipamentos disponíveis, evitando rankings injustos baseados exclusivamente no consumo absoluto.

## 12. Simulador energético

Implemente um simulador interativo que permita avaliar o impacto de mudanças no ambiente.

O usuário deverá conseguir configurar:

- Quantidade de equipamentos;
- Potência individual;
- Horas de utilização;
- Dias de funcionamento;
- Tarifa energética;
- Percentual de redução pretendido;
- Custo de substituição dos equipamentos.

Exemplos de simulação:

- Substituição de lâmpadas fluorescentes por LED;
- Redução do tempo de utilização de aparelhos de ar-condicionado;
- Desligamento automático de equipamentos;
- Substituição de computadores por modelos mais eficientes;
- Instalação de painéis solares.

Apresente consumo atual, consumo projetado, economia, investimento e payback.

Distinga resultados simulados de resultados efetivamente medidos.

## 13. Gerenciamento de tarifas

Permita configurar:

- Tarifa por kWh;
- Bandeiras tarifárias;
- Horários de ponta e fora de ponta;
- Tarifas diferenciadas;
- Tributos;
- Custos fixos;
- Encargos;
- Histórico de tarifas.

Diferencie a estimativa de custo variável de uma estimativa completa da fatura elétrica.

Não dependa de tarifas fixas diretamente no código-fonte.

## 14. Indicadores ambientais

Calcule indicadores como:

- Energia economizada;
- Consumo evitado;
- Emissões evitadas de CO₂ equivalente;
- Evolução da eficiência energética;
- Consumo por metro quadrado;
- Consumo por ocupante;
- Consumo por hora de funcionamento.

Utilize fatores de emissão configuráveis, versionados e acompanhados de sua fonte.

Não apresente equivalências ambientais arbitrárias ou afirmações de neutralidade de carbono sem fundamentação.

## 15. Firmware ESP32

Desenvolva um firmware modular em C++ utilizando PlatformIO.

Suporte inicialmente:

- ESP32;
- ESP32-C3;
- Sensores da família SCT-013;
- Medidores compatíveis com PZEM-004T;
- HC-SR501;
- BME280;
- Fontes de telemetria simuladas.

Implemente drivers independentes para cada sensor.

O firmware deverá possuir:

- Configuração de rede Wi-Fi;
- Comunicação MQTT;
- Reconexão automática;
- Sincronização de horário;
- Identificação única do dispositivo;
- Calibração de sensores;
- Watchdog;
- Buffer local de leituras;
- Tratamento de falhas;
- Logs;
- Configuração do intervalo de transmissão;
- Atualização OTA autenticada;
- Suporte a modos de baixo consumo quando aplicável.

Documente as limitações de cada sensor.

Não proponha conexões improvisadas diretamente à rede elétrica. Os experimentos estudantis deverão utilizar baixa tensão segura, e instalações reais deverão utilizar medidores adequados, isolamento, proteção e acompanhamento profissional qualificado.

## 16. Protocolo MQTT

Utilize tópicos padronizados:

```text
eletromonitor/v1/{organizationId}/{deviceId}/telemetry
eletromonitor/v1/{organizationId}/{deviceId}/status
eletromonitor/v1/{organizationId}/{deviceId}/events
eletromonitor/v1/{organizationId}/{deviceId}/config
eletromonitor/v1/{organizationId}/{deviceId}/heartbeat
```

Exemplo de mensagem:

```json
{
  "schemaVersion": 1,
  "messageId": "0192f132-72b8-7000-8000-000000000001",
  "deviceId": "ESP32-001",
  "timestamp": "2026-11-26T12:00:00Z",
  "voltage": 220.4,
  "current": 2.35,
  "activePower": 495.2,
  "apparentPower": 517.94,
  "powerFactor": 0.956,
  "frequency": 60.0,
  "energyTotalKwh": 125.72,
  "temperature": 24.8,
  "humidity": 62.5,
  "motionDetected": true,
  "measurementMode": "MEASURED",
  "simulated": false
}
```

Implemente:

- Validação de mensagens;
- Versionamento do protocolo;
- QoS adequado;
- Last Will and Testament;
- TLS;
- Autenticação individual dos dispositivos;
- Controle de acesso por tópico;
- Proteção contra duplicação de mensagens;
- Identificação de dispositivos offline.

Crie contratos JSON Schema compartilhados entre os componentes.

## 17. Simulador de dispositivos IoT

O projeto deverá funcionar completamente sem hardware físico.

Desenvolva um simulador em Python capaz de representar:

- Salas de aula;
- Laboratórios;
- Computadores;
- Lâmpadas;
- Aparelhos de ar-condicionado;
- Projetores;
- Motores;
- Refrigeradores;
- Equipamentos industriais.

O simulador deverá reproduzir:

- Horários de aula;
- Intervalos;
- Fins de semana;
- Equipamentos esquecidos ligados;
- Consumo em standby;
- Picos de consumo;
- Variações de temperatura;
- Falhas de sensores;
- Quedas de conexão;
- Mensagens duplicadas;
- Leituras atrasadas;
- Reinicialização de dispositivos.

Permita configurar cenários por arquivos JSON ou YAML.

Crie uma CLI semelhante a:

```bash
python -m simulator \
  --scenario school \
  --devices 20 \
  --interval 5 \
  --broker localhost
```

Utilize sementes aleatórias configuráveis para possibilitar testes reproduzíveis.

## 18. Alertas e notificações

Implemente alertas configuráveis para:

- Consumo excessivo;
- Dispositivo offline;
- Consumo fora do expediente;
- Limite financeiro excedido;
- Meta não atingida;
- Anomalia energética;
- Falha de comunicação.

Suporte:

- Notificações internas;
- E-mail;
- Webhooks;
- Integrações futuras.

Inclua estados de reconhecimento, resolução, reincidência e falso positivo.

Evite notificações repetitivas utilizando deduplicação e períodos de silêncio configuráveis.

## 19. Relatórios

Permita gerar relatórios:

- Diários;
- Semanais;
- Mensais;
- Anuais;
- Por unidade;
- Por ambiente;
- Por equipamento;
- De sustentabilidade;
- De eficiência energética;
- De desperdícios identificados.

Disponibilize exportação em:

- PDF;
- CSV;
- XLSX;
- JSON.

Cada relatório deverá informar a origem dos dados, o período analisado e eventuais limitações das medições.

## 20. Interface de usuário

Crie as seguintes páginas:

- Landing page;
- Login;
- Cadastro;
- Recuperação de senha;
- Dashboard;
- Monitoramento em tempo real;
- Organizações e unidades;
- Ambientes;
- Equipamentos;
- Dispositivos IoT;
- Análise energética;
- Intelligence;
- Alertas;
- Recomendações;
- Sustentabilidade;
- Metas e campanhas;
- Simulador;
- Tarifas;
- Relatórios;
- Integrações;
- Administração;
- Configurações;
- Perfil;
- Documentação;
- Central de ajuda.

Utilize uma identidade visual profissional relacionada a energia, sustentabilidade e tecnologia.

Evite aparência genérica de interfaces geradas por IA, excesso de gradientes, cards desnecessários e elementos puramente decorativos.

Implemente tema claro e escuro, acessibilidade, responsividade, navegação por teclado, estados de carregamento, tratamento de erros e telas vazias adequadas.

## 21. Segurança

Implemente:

- Autenticação;
- Autorização baseada em papéis;
- Isolamento entre organizações;
- Rate limiting;
- Validação de entradas;
- Controle de acesso aos dispositivos;
- Rotação e revogação de credenciais;
- Logs de auditoria;
- Proteção contra SQL Injection;
- Proteção contra XSS;
- Configuração adequada de CORS e CSP;
- Gerenciamento seguro de segredos;
- Política de retenção de dados.

Papéis iniciais:

- Super Administrator;
- Organization Administrator;
- Energy Manager;
- Technician;
- Teacher;
- Student;
- Viewer.

Não registre informações pessoais desnecessárias. O monitoramento de ocupação deverá ser agregado e não poderá identificar individualmente estudantes ou funcionários.

## 22. Eficiência do próprio EletroMonitor

Como o projeto possui uma proposta sustentável, o próprio software deverá consumir poucos recursos computacionais.

Implemente:

- Processamento eficiente de telemetria;
- Ingestão em lotes quando apropriado;
- Agregações temporais;
- Políticas de retenção;
- Compactação de dados;
- Intervalos adaptativos de transmissão;
- Redução de requisições desnecessárias;
- Lazy loading;
- Consultas otimizadas;
- Limites de utilização de CPU e memória;
- Monitoramento da utilização de recursos.

Crie um perfil Docker Compose mínimo, adequado a computadores de baixo desempenho, e um perfil completo para ambientes de produção.

Realize benchmarks de consumo de CPU, RAM, armazenamento e tráfego de rede.

Não confunda utilização de recursos computacionais com medição direta de consumo energético.

## 23. Testes

Implemente testes:

- Unitários;
- De integração;
- End-to-end;
- De segurança;
- De contratos MQTT;
- De firmware;
- De desempenho;
- De recuperação de falhas;
- De cálculos energéticos e financeiros.

Utilize preferencialmente:

- JUnit;
- Mockito;
- Testcontainers;
- Playwright;
- Pytest;
- Unity Test Framework para PlatformIO;
- k6.

Priorize testes das regras críticas, especialmente:

- Cálculo de energia;
- Cálculo de custos;
- Detecção de desperdícios;
- Autorização;
- Isolamento entre organizações;
- Ingestão de telemetria;
- Tratamento de leituras duplicadas.

## 24. CI/CD

Configure GitHub Actions para executar:

- Build;
- Lint;
- Testes;
- Análise estática;
- Verificação de dependências;
- Gitleaks;
- CodeQL;
- Geração de SBOM;
- Build de imagens Docker;
- Compilação do firmware;
- Releases versionadas.

Nenhuma alteração deverá ser considerada concluída caso os testes relevantes ou o build estejam falhando.

## 25. Documentação

Produza documentação completa sobre:

- Instalação;
- Configuração;
- Arquitetura;
- API REST;
- Protocolo MQTT;
- Modelo de dados;
- Segurança;
- Firmware;
- Simulador;
- Componentes eletrônicos;
- Calibração;
- Limitações das medições;
- Desenvolvimento local;
- Deploy;
- Troubleshooting;
- Contribuição open-source.

Adicione diagramas Mermaid de arquitetura, sequência, entidades, implantação e comunicação IoT.

Crie também um estudo de caso demonstrativo denominado **Escola Sustentável**, contendo um plano de implementação piloto, orçamento estimado, metodologia de avaliação e metas de economia energética.

Não invente resultados de uma implementação real.

## 26. Roadmap de implementação

Divida o desenvolvimento nas seguintes milestones:

### M00 — Repository Audit
Auditoria, documentação e planejamento.

### M01 — Project Foundation
Estrutura inicial, Docker Compose, convenções e CI.

### M02 — Authentication and Organizations
Autenticação, usuários, permissões e organizações.

### M03 — Energy Infrastructure
Unidades, edifícios, ambientes, circuitos e equipamentos.

### M04 — MQTT Infrastructure
Broker, contratos, segurança e gerenciamento de dispositivos.

### M05 — Device Simulator
Simulador funcional de dispositivos IoT.

### M06 — Telemetry Ingestion
Recebimento, validação e armazenamento da telemetria.

### M07 — Energy Calculation Engine
Cálculos elétricos, energéticos e financeiros.

### M08 — Dashboard
Interface funcional com dados reais ou simulados identificados.

### M09 — Real-Time Monitoring
WebSockets ou SSE e gerenciamento de conexões.

### M10 — EletroMonitor Intelligence
Detecção de desperdícios baseada em regras.

### M11 — Alerts and Notifications
Gerenciamento de alertas e notificações.

### M12 — Sustainability
Metas, campanhas e indicadores ambientais.

### M13 — Tariffs and Financial Analysis
Tarifas, projeções e análise financeira.

### M14 — Energy Simulator
Simulação de cenários de eficiência energética.

### M15 — Reporting
Relatórios e exportações.

### M16 — ESP32 Firmware
Firmware, drivers, comunicação e calibração.

### M17 — Physical Prototype
Documentação e validação do protótipo em condições seguras.

### M18 — Observability and Optimization
Métricas, logs, traces e otimização de recursos.

### M19 — Security and Quality Assurance
Auditoria de segurança e testes completos.

### M20 — Production Release
Documentação final, deploy e release estável.

## 27. Critérios de aceitação do MVP

O MVP será considerado funcional quando for possível:

1. Iniciar a infraestrutura utilizando Docker Compose.
2. Criar uma organização e cadastrar uma escola.
3. Cadastrar salas e equipamentos.
4. Simular dispositivos enviando dados via MQTT.
5. Armazenar e consultar o histórico energético.
6. Visualizar dados em tempo real no dashboard.
7. Detectar um equipamento ligado fora do horário.
8. Gerar um alerta de desperdício.
9. Estimar consumo e custos.
10. Gerar um relatório de eficiência energética.
11. Executar os testes automatizados.
12. Demonstrar todo o fluxo sem hardware físico.

## 28. Instruções finais de execução

Comece pela milestone M00.

Após a auditoria, crie o planejamento detalhado das demais etapas, subdividindo cada milestone em tarefas pequenas e testáveis.

Para cada milestone:

- Defina objetivos;
- Identifique dependências;
- Implemente as funcionalidades;
- Adicione testes;
- Atualize a documentação;
- Execute as verificações;
- Registre limitações e decisões técnicas;
- Atualize o roadmap;
- Apresente um resumo das alterações realizadas.

Não declare funcionalidades concluídas sem implementação e verificação.

Priorize a entrega de um MVP vertical funcional antes de desenvolver recursos avançados. Evite microserviços prematuros, dependências excessivas e abstrações desnecessárias.

O resultado final deverá ser um sistema profissional, sustentável, seguro, extensível e capaz de demonstrar benefícios mensuráveis na eficiência energética.