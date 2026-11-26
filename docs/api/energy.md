# Energia e custo variável

A API calcula energia importada a partir da telemetria armazenada e retorna a cobertura do período. Os resultados mantêm a origem `simulated` do ambiente. O custo variável usa apenas a energia importada e a tarifa por kWh vigente. A estimativa completa da fatura, com bandeiras, impostos, custos fixos e tarifas por horário, está planejada para M13.

## Consultar energia

Envie o JWT da sessão no cabeçalho `Authorization` e consulte `GET /api/organizations/{organizationId}/energy/summary`.

| Parâmetro | Comportamento |
| --- | --- |
| `from` e `to` | Instantes ISO 8601 com fuso. O início é inclusivo e o fim é exclusivo. |
| `grouping` | `TOTAL` retorna o total. `HOUR`, `DAY` e `MONTH` também retornam os respectivos intervalos no fuso da organização. |
| `installationId` | UUID opcional para considerar medidores de referência desta instalação e de seus descendentes. |
| `deviceId` | UUID opcional para consultar diretamente um dispositivo. Escolha este parâmetro ou `installationId`. |
| `maxGapSeconds` | Maior intervalo aceito entre amostras. O padrão é 300 segundos, com faixa permitida de 1 a 3600. |

Com os dois filtros de escopo vazios, a consulta seleciona os medidores de referência da organização. Um medidor de referência em um circuito cobre seu ramo da árvore na consulta agregada. Os medidores dos equipamentos desse circuito continuam acessíveis em consultas específicas. A seleção usa a configuração atual e a instalação registrada na ingestão de cada amostra. Uma transferência de dispositivo interrompe a série entre instalações. A cobertura se refere aos medidores selecionados. Áreas sem medidor ficam fora da estimação.

A resposta contém `meters`, `total`, `buckets` e `appliedTariffs`. Em `meters`, cada dispositivo informa quantas amostras entraram na janela, reinícios detectados e a última leitura normalizada disponível. O resumo separa `measuredKwh` de `estimatedKwh` e `counterKwh` de `integratedKwh`. `coveredMeterSeconds` representa os segundos sustentados por dados, somados por medidor. `expectedMeterSeconds` é a duração do período multiplicada pelo total de medidores selecionados. `coverage` é a razão entre esses campos e `complete` indica cobertura integral.

`energyKwh` é nulo quando nenhum intervalo tem dados suficientes. Zero representa dados válidos sem energia importada. `variableCost` é nulo quando nenhum intervalo válido tem tarifa. Quando parte da energia está sem tarifa, `variableCost` representa o subtotal conhecido e `unpricedEnergyKwh` informa a energia fora dele. `pricedMeterSeconds` informa a cobertura da tarifa sobre os intervalos calculados. `appliedTariffs` identifica as versões usadas.

Uma consulta horária aceita até 31 dias. As demais aceitam até 367 dias, até 50 medidores e até 250 mil registros de telemetria e de reinício, incluindo as amostras usadas nas bordas. Se o volume ultrapassar esses limites, a API retorna HTTP 422 para que o cliente divida a consulta em períodos ou escopos menores.

## Cadastrar tarifas e medidores

Todos os caminhos abaixo partem de `/api/organizations/{organizationId}/energy`. Membros da organização podem consultar a configuração e os cálculos. Administradores e gestores de energia podem cadastrar tarifas. Técnicos também podem configurar medidores de referência.

| Método e caminho | Comportamento |
| --- | --- |
| `GET /tariffs` | Lista versões de tarifa por vigência, da mais recente à mais antiga. Aceita `offset` e `limit`. |
| `POST /tariffs` | Adiciona uma vigência com `effectiveAt`, `ratePerKwh` não negativo e `currency` em ISO 4217. |
| `GET /reference-meters` | Lista os medidores designados. `attached` identifica vínculos ainda válidos. Aceita `offset` e `limit`. |
| `PUT /reference-meters/{installationId}` | Recebe `deviceId` e designa um dispositivo vinculado à instalação ativa. |
| `DELETE /reference-meters/{installationId}` | Remove a designação. |

Cada tarifa passa a valer em seu instante de vigência. A próxima versão encerra a anterior. A primeira versão define a moeda da organização para este cálculo. Uma vigência repetida ou troca de moeda retorna HTTP 409. É permitido cadastrar uma vigência passada. Nesse caso, consultas históricas usam a linha do tempo revisada. A API informa os identificadores das tarifas aplicadas para rastreabilidade.

## Método de cálculo

Potência aparente em VA usa o valor do medidor ou tensão RMS × corrente RMS. Potência ativa em W usa o valor reportado ou potência aparente × fator de potência. Se o hardware mede apenas corrente, o cálculo exige as hipóteses explícitas de tensão nominal e fator de potência no contrato e marca a origem como `ESTIMATED`. A potência reativa em var preserva somente o valor informado pelo sensor, inclusive seu sinal.

O cálculo ordena pelo horário do evento e usa a amostra recebida mais recentemente quando duas têm o mesmo horário. Os intervalos usam a diferença de um contador acumulado de importação monotônico, quando disponível nos dois extremos. Nos demais casos, a potência ativa é interpolada linearmente e apenas a parte positiva da curva conta como importação. Reinícios reportados e reduções no contador interrompem a série. Lacunas maiores que o limite, mudanças de instalação e extremos sem grandezas suficientes reduzem a cobertura.

O motor corta os intervalos nas bordas da consulta, nos limites dos agrupamentos e nas mudanças de tarifa. A divisão de um intervalo medido pelo contador distribui o delta proporcionalmente ao tempo. A integração pela potência mantém a interpolação nesses cortes. Os cálculos usam decimal e arredondam energia e custo apenas na resposta, com até nove casas decimais. [Decisão sobre o cálculo](../adr/0007-energy-calculation.md) · [Telemetria e retenção](telemetry.md)

## Consultar dados do painel

`GET /api/organizations/{organizationId}/energy/dashboard` aceita `from` e `through` como datas `YYYY-MM-DD`, ambas inclusivas, no fuso da organização. Também aceita `grouping`, `installationId` ou `deviceId` e `compare=true`. O resumo `current` usa o instante da consulta quando a data final é hoje. O campo `previous` usa o período anterior equivalente quando solicitado. `comparisonLimited` sinaliza quando o volume ou a janela desse período impede a comparação.

Os medidores retornam consumo e custo individuais em `result` e a última leitura com potência ativa em `latestActiveSample`. As estatísticas `electrical` dos medidores e dos agrupamentos incluem médias de tensão, corrente e potência ativa, pico observado e quantidade de amostras de potência, inclusive as estimadas. `places` identifica instalações e ambientes dos medidores. `presence` retorna quantidades online, offline e desconhecidas no instante da consulta, para o escopo solicitado.

`GET /api/organizations/{organizationId}/energy/dashboard/scopes?search=…` pesquisa instalações ativas e dispositivos por nome ou contexto. Retorna até 80 opções e indica quando a busca pode ser refinada. As duas rotas exigem acesso à organização. [Guia do painel](../dashboard.md)
