# ADR 0007 — Cálculo de energia e custo variável

**Estado** Aceita para M07.

O cálculo opera diretamente sobre a telemetria confirmada do PostgreSQL em uma transação de leitura consistente. A consulta percorre os campos necessários em lotes. O motor preserva as amostras, faz os cálculos com decimal e mantém a origem, a cobertura e as versões de tarifa no resultado. Agregações persistidas e projeção para InfluxDB seguem na M18.

O contador acumulado de importação tem prioridade quando o intervalo respeita o limite de lacuna e permanece monotônico. A alternativa é integrar potência ativa válida. Reinício, troca de instalação, ausência de dados ou lacuna longa interrompem a continuidade. A atribuição entre versões de tarifa ou agrupamentos temporais usa uma hipótese uniforme para o delta de contador e interpolação linear para potência ativa.

A organização configura uma série de tarifas variáveis e pode designar um medidor por instalação. Um medidor ancestral substitui os medidores descendentes na consulta agregada do ramo. A seleção atual preserva um caminho explícito de cálculo. A troca de um medidor de referência muda a seleção dos resumos históricos, e os dispositivos anteriores continuam disponíveis por UUID. Consultas mostram a cobertura pelos medidores efetivamente selecionados. [API de energia](../api/energy.md)
