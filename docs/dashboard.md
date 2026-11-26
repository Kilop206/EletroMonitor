# Painel energético

Entre na plataforma e abra **Painel energético** na organização. O painel consulta o PostgreSQL pela API de energia. A indicação **Dados simulados** aparece quando a API está no modo de demonstração.

Use **Hoje**, **Últimos 7 dias**, **Este mês** ou **Este ano** para trocar o período. Também é possível informar um intervalo manual e aplicar os filtros. As datas seguem o fuso da organização. Quando o intervalo chega ao dia atual, a cobertura considera o tempo decorrido até a consulta. O filtro de escopo aceita a organização inteira, uma unidade, uma instalação ou um dispositivo. Use a busca para localizar opções por nome.

## Leitura dos indicadores

- **Consumo no período** apresenta a energia importada, com a parcela estimada identificada.
- **Custo variável** usa as tarifas cadastradas. O painel informa quando existe energia sem tarifa.
- **Cobertura dos medidores** mostra a relação entre os intervalos calculados e os intervalos esperados para os medidores selecionados.
- **Última potência** mostra o último valor de potência ativa disponível para um medidor do escopo e indica sua data. O instante e o medidor identificam a leitura exibida.
- **Estado dos dispositivos** usa a presença observada no momento da consulta. **Atualizar dados** refaz a consulta do período e do escopo. O fluxo contínuo é M09.

Em **Análise**, alterne entre consumo, grandezas elétricas, ambientes, equipamentos, horários, mapa de calor, picos e custos. Ambiente, equipamento e custos mostram a distribuição entre os medidores usados no cálculo. Quando um medidor do circuito cobre o ramo, use o escopo do equipamento ou do dispositivo para vê-lo por separado.

Horários usam totais das amostras agrupadas por hora local em consultas de até 31 dias. O mapa de calor distribui energia por dia da semana e semana do calendário. Os históricos elétricos mostram a média disponível em cada intervalo. Picos mostram a maior amostra de potência ativa entre os medidores selecionados em cada intervalo.

O gráfico de consumo permite comparar com um período anterior de igual duração no calendário da organização. Em um período que acaba hoje, o anterior vai até a hora local equivalente. Use **Ver dados em tabela** para ler os valores pelo teclado ou com um leitor de tela. **Exportar CSV** baixa os dados da análise atual, com escopo, fuso, período e origem. A comparação, quando visível, inclui os horários e os valores do período anterior.

## Primeiro cálculo

Para consultar o histórico de um único medidor, selecione o dispositivo no escopo. Para somar a organização ou uma instalação, um administrador, gestor de energia ou técnico pode escolher um dispositivo já vinculado à instalação em **Configurar cálculo**. Administradores e gestores também podem cadastrar a tarifa variável nessa seção. Informe a vigência em UTC e a moeda ISO 4217. [API de energia e custo](api/energy.md)

As preferências de idioma e tema ficam no navegador. A página inicial, o painel e a navegação compartilhada estão disponíveis em português e inglês. Formulários legados de cadastro, instalações e dispositivos mantêm o texto existente em português nesta etapa.

Telemetria contínua, alertas, emissões, metas de sustentabilidade e estimativas de economia acompanham os módulos correspondentes do roteiro. [Roadmap](ROADMAP.md)

## Créditos

A fotografia da página inicial é de David Kosling, USDA. O arquivo de origem está identificado como domínio público. [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Photovoltaic_Panels_Reap_Solar_Energy_on_Farms_(20240809-USDA-RD-DCK-0329).jpg)
