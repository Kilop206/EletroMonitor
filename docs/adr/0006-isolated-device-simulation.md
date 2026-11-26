# ADR 0006 — Simulação isolada de dispositivos

**Estado** Aceita para M05.

O simulador roda como CLI Python fora da aplicação web, da API e das imagens de produção. A demonstração usa um projeto Compose com volumes, portas, CA e credenciais separados. Os dispositivos se autenticam com o mesmo fluxo de provisionamento da instalação física e todas as mensagens carregam `simulated: true`. A M06 usará esse sinal para controlar a ingestão nos diferentes ambientes.

Cenários são arquivos JSON com perfis por equipamento, calendário local e regras de falha por passo. O relógio do modelo, a rede MQTT e o relógio real das transições de conexão têm responsabilidades independentes. A saída de dados do modelo usa semente e IDs determinísticos, o que permite reproduzir uma duplicata ou um atraso em testes. O LWT e os status de conexão recebem identificadores a cada sessão de rede.

Cada dispositivo possui uma conexão TLS e um buffer limitado em memória. A aplicação dos intervalos de atraso conserva a data e o ID da amostra. O buffer permite reconexão durante a sessão da CLI. O volume limitado de dispositivos por processo e a ausência de persistência da fila mantêm essa ferramenta adequada para demonstração e teste local. [Guia do simulador](../simulator.md)
