# ADR 0008 — Dados e renderização do painel

**Estado** Aceita para M08.

O painel reaproveita a seleção de medidores, o período e as tarifas do motor de energia. Estatísticas de tensão, corrente e potência são calculadas durante a mesma leitura da telemetria, por amostras disponíveis. O pico representa uma amostra observada. A interface recebe o consumo e custo por medidor, a localização exibida e um instante de consulta da presença.

O servidor interpreta datas civis no fuso da organização. O dia atual usa o instante da consulta como fim do intervalo. A comparação é opcional e usa o período anterior correspondente no calendário local. O cliente mantém a seleção aplicada durante a exportação e conserva valores ausentes como células vazias.

Os gráficos usam Apache ECharts com Canvas e carregamento sob demanda. As opções usam texto formatado no Canvas, e a interface oferece uma tabela acessível e CSV com proteção contra fórmulas de planilha. A atualização do painel é manual nesta etapa. [Guia do painel](../dashboard.md) · [Importação por módulos no Apache ECharts](https://echarts.apache.org/handbook/en/basics/import/)
