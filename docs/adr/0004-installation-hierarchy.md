# ADR 0004 — Hierarquia das instalações e horários de funcionamento

**Estado** Aceita para M03.

O módulo usa uma tabela de instalações com seis tipos. A chave estrangeira composta verifica organização, ID e tipo do nível superior. A hierarquia tem profundidade fixa. Um ambiente pode ficar diretamente em um edifício e um equipamento pode ficar diretamente em um ambiente, pois nem toda instalação tem andares cadastrados ou circuitos mapeados. A unidade tem categoria explícita. Sua categoria descreve o uso sem alterar a semântica do cadastro.

Tipo e vínculo com o nível superior são fixados na criação. Uma instalação é arquivada após seus descendentes ativos e pode ser restaurada quando seu nível superior estiver ativo. O ID é preservado para futuras referências de dispositivos e telemetria. Alterações verificam a versão vista pelo usuário e usam o mesmo lock por organização da gestão de permissões. A transação grava o resultado, uma revisão com os estados anterior e atual e o evento na auditoria da organização.

Campos de capacidade elétrica em W, área em m² e ocupação máxima planejada são metadados opcionais. Cadastro de capacidade e avaliação da agenda não indicam consumo observado nem presença de pessoas.

Os horários recorrentes e as exceções por data são armazenados na mesma linha versionada da instalação. Calendário ausente procura o primeiro calendário definido no caminho ascendente. Um calendário vazio representa funcionamento fechado, com abertura apenas nas exceções correspondentes. A avaliação converte o instante para o fuso da organização e usa hora local. Uma exceção substitui o horário do dia, inclusive trechos de um turno que começou no dia anterior. Horários atravessam a meia-noite se o fechamento é anterior à abertura. As duas ocorrências de uma hora repetida em uma mudança de fuso usam a mesma regra de calendário.

O módulo de dispositivos poderá usar a chave `(organization_id, installation_id)` na associação. Tarifas serão versionadas no motor de energia e no módulo financeiro. A avaliação de um instante pela API de instalações usa a configuração vigente no momento da consulta. O histórico disponibiliza as revisões para uma futura avaliação retrospectiva dos alertas.
