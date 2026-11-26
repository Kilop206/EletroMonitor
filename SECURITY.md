# Segurança

O projeto está em desenvolvimento. As versões com manutenção formal serão registradas na primeira release estável.

Para relatar uma vulnerabilidade, use o recurso privado de aviso de segurança no GitHub do projeto, quando habilitado. Caso o recurso esteja indisponível, solicite um canal privado a um mantenedor sem incluir os detalhes em uma issue pública. Inclua versão ou commit, impacto, área afetada e uma descrição reproduzível com dados de teste. Remova credenciais e informações pessoais do relato.

O Compose atual vincula a interface ao loopback. Defina as credenciais por ambiente e mantenha `.env` e chaves fora do controle de versão. A validação de deploy, TLS e políticas operacionais faz parte do [roadmap](docs/ROADMAP.md).

O serviço usa uma chave JWT de pelo menos 32 bytes aleatórios. A revogação de sessões, a política de cookies e os limites por IP estão documentados no [ADR de identidade](docs/adr/0003-identity-and-tenancy.md). A sobreposição `docker-compose.mail.yml` é exclusiva de desenvolvimento e testes locais.
