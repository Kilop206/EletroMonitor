# ADR 0001 — Monólito modular e perfis de implantação

**Estado** Aceita em 2026-11-26.

## Contexto

O mesmo produto deve funcionar em computadores modestos e atender a instalações com organizações independentes. O repositório inicial está vazio e o primeiro fluxo deve rodar sem hardware.

## Decisão

Uma aplicação Spring Boot organiza o código em módulos de identidade, instalações, dispositivos, telemetria, energia, Intelligence, alertas, sustentabilidade e relatórios. Cada módulo é dono das suas tabelas e expõe operações ou eventos para os demais. Angular roda como aplicação web separada, sob a mesma origem da API em produção. PostgreSQL e Flyway sustentam o primeiro fluxo transacional, e Mosquitto faz o transporte IoT.

- `minimal` é a base do Compose, com web, API, PostgreSQL e broker. A configuração local usa portas publicadas seletivamente e vínculo ao loopback quando necessário.
- `demo` é opt-in, usa projeto Compose, credenciais, volumes e broker isolados e admite apenas dispositivos de cenário. A API identifica a origem dos dados e o perfil de produção rejeita telemetria simulada.
- `full` adiciona o armazenamento dedicado de séries temporais e a observabilidade conforme [ADR 0002](0002-telemetry-consistency.md). As credenciais e o TLS devem ser provisionados antes de exposição fora do host.

O ambiente de desenvolvimento começa com Java 17/Spring Boot 4.1 e Angular 21/Node 24. As versões de patch do framework e das dependências web estão em manifests e lockfile. A linha 4.1 recebe suporte open-source, relevante para as próximas etapas de autenticação. [Compatibilidade Angular](https://angular.dev/reference/versions) · [Requisitos do Spring Boot](https://docs.spring.io/spring-boot/4.1/system-requirements.html) · [Release do Spring Boot 4.1.3](https://spring.io/blog/2026/11/20/spring-boot-4-1-3-available-now/)

## Consequências

As transações críticas podem residir em uma instância da API e no mesmo banco. Testes de integração devem cobrir autorização e invariantes nas fronteiras entre módulos. O dimensionamento inicial é vertical e a introdução de processos ou caches adicionais depende de medições do M18.
