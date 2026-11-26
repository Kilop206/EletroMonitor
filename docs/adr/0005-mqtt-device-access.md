# ADR 0005 — Transporte MQTT e acesso por dispositivo

**Estado** Aceita para M04.

O Mosquitto roda por sobreposição Compose com TLS e plugin Dynamic Security. As instalações que ainda usam apenas cadastro podem iniciar a base web e PostgreSQL sem broker. O Compose vincula o listener ao loopback por padrão. O certificado tem verificação de cadeia e de nome na API e nos testes do dispositivo. A chave TLS do broker fica fora do contêiner da API. [Imagem oficial](https://hub.docker.com/_/eclipse-mosquitto/) · [Dynamic Security](https://mosquitto.org/documentation/dynamic-security/)

O catálogo preserva o ID MQTT por organização e associa o dispositivo a uma instalação ativa via chave estrangeira composta. O broker associa a credencial ao par organização e ID e exige o `clientId` emitido para essa conta. O dispositivo publica apenas em seus quatro tópicos de dados e assina somente seu tópico `config`. As regras são literais. O serviço administra o broker por uma conexão TLS separada e valida a confirmação de cada alteração pelas respostas correlacionadas do plugin.

A emissão retorna uma senha aleatória uma única vez após confirmação e commit. A rotação remove a credencial anterior e desconecta o cliente. PostgreSQL guarda o estado e as evidências da operação, e o Mosquitto guarda o hash da senha no volume do plugin. A operação usa a versão do cadastro e grava um estado de reconciliação antes de alterar o broker. Uma confirmação ausente mantém o estado inconclusivo para o operador repetir a emissão ou revogação com a versão atual. A senha nunca é gravada em auditoria ou em resposta de consulta do catálogo.

A M04 consulta a conexão diretamente no broker sob demanda. A mensagem de última vontade do MQTT (`LWT`) informa queda abrupta e o `heartbeat` fornece evidência adicional ao fluxo futuro de ingestão. Os esquemas e fixtures validam o conteúdo em testes e pela CLI. A deduplicação em banco e a persistência do histórico de presença e telemetria entram na M06.
