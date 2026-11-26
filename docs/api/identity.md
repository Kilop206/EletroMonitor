# API de identidade e organizações

A API usa o mesmo host da web. Requisições com corpo esperam `Content-Type: application/json`. Operações protegidas usam `Authorization: Bearer <JWT>`. A aplicação apresenta horários das organizações usando identificadores IANA, como `America/Sao_Paulo`.

| Método e caminho | Entrada | Resultado |
| --- | --- | --- |
| `POST /api/auth/register` | `email` | `202`, com link de confirmação para endereços elegíveis |
| `POST /api/auth/confirm` | `token`, `displayName`, `password` | `204` após consumir o token de uso único |
| `POST /api/auth/login` | `email`, `password` | `200`, `accessToken`, `userId` e cookie de renovação |
| `POST /api/auth/refresh` | `X-EletroMonitor-Session: 1` e cookie, quando disponível | `200`, novo JWT e cookie rotacionado, ou `204` sem cookie |
| `POST /api/auth/logout` | Cookie e `X-EletroMonitor-Session: 1` | `204`, sessão revogada e cookie removido |
| `POST /api/auth/forgot-password` | `email` | `202`, com link de recuperação para endereços elegíveis |
| `POST /api/auth/reset-password` | `token`, `password` | `204`, senha substituída e sessões existentes revogadas |
| `GET /api/auth/me` | JWT | Perfil da conta autenticada |
| `GET /api/organizations` | JWT, `offset` e `limit` opcionais | Organizações acessíveis e papel efetivo |
| `POST /api/organizations` | JWT, `name`, `timezone` | `201`, organização criada e vínculo administrativo |
| `GET /api/organizations/{id}` | JWT | Dados da organização e papel efetivo |
| `PUT /api/organizations/{id}` | Administrador, `name`, `timezone` | Organização atualizada |
| `GET /api/organizations/{id}/members` | Administrador, paginação opcional | IDs, nomes e papéis dos membros |
| `PUT /api/organizations/{id}/members/{userId}` | Administrador, `role` | `204`, vínculo criado ou alterado |
| `DELETE /api/organizations/{id}/members/{userId}` | Administrador | `204`, vínculo removido |
| `GET /api/organizations/{id}/activity` | Administrador, paginação opcional | Histórico de alterações administrativas |

`offset` começa em zero. `limit` tem valor padrão 50 e aceita de 1 a 100. Um usuário sem vínculo recebe `404` para a organização consultada. O papel global `SUPER_ADMIN` acessa todas as organizações. `ORGANIZATION_ADMIN` administra a organização atribuída. `ENERGY_MANAGER`, `TECHNICIAN`, `TEACHER`, `STUDENT` e `VIEWER` podem consultar a organização atribuída e recebem `403` para operações administrativas. Os módulos seguintes definem as permissões específicas de energia, dispositivo e sustentabilidade para esses papéis.

Dados inválidos retornam `400`. Credenciais inválidas, JWT revogado ou um token de renovação já usado retornam `401`. Alterar ou remover o último administrador retorna `409`. As operações de cadastro, login e recuperação compartilham um limite de 20 solicitações por IP por minuto. Renovações com cookie têm um limite separado de 120 por IP por minuto. O cadastro e a recuperação retornam `503` quando o serviço está sem configuração SMTP. Em operação, o `202` registra o recebimento da solicitação e a entrega deve ser conferida na caixa de entrada.
