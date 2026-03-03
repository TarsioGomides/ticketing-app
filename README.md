# Sistema de Gestão de Chamados — Multi-Tenant

Backend RESTful para gestão de chamados (tickets) multi-tenant, desenvolvido com Java 17 + Spring Boot 3.2.

## Sumário

1. [Decisões de Design e Arquitetura](#decisões-de-design-e-arquitetura)
2. [Como Rodar](#como-rodar)
3. [Stack](#stack)
4. [Arquitetura](#arquitetura)
5. [Documentação da API (Swagger)](#documentação-da-api-swagger)
6. [Endpoints Principais](#endpoints-principais)
7. [Usuários Padrão](#usuários-padrão-seed)
8. [Testes](#testes)
9. [CSV de Importação](#csv-de-importação)
10. [Variáveis de Ambiente](#variáveis-de-ambiente)

---

## Decisões de Design e Arquitetura

### Repositórios no domain/ — Pragmatismo na Clean Architecture

Na Clean Architecture em sentido estrito, a camada `domain/` deve conter apenas interfaces puras, sem nenhuma dependência de framework externo. Os repositórios seriam declarados como contratos agnósticos (ex.: `TicketRepository` com métodos `save`, `findById`, `findAll`) e as implementações concretas — que dependem do Spring Data JPA — ficariam em `infrastructure/persistence/`, onde a dependência de framework pertence. Essa separação permite trocar o mecanismo de persistência (JPA → JDBC, MongoDB, etc.) sem tocar na camada de domínio.

Neste projeto, as interfaces de repositório vivem em `domain/repository/` e estendem diretamente `JpaRepository` e `JpaSpecificationExecutor` do Spring Data, introduzindo uma dependência de framework no domínio. Essa é uma concessão consciente à simplicidade: elimina a necessidade de criar interfaces agnósticas + adapters de infraestrutura sem nenhum impacto prático ao resultado. Numa aplicação monolítica com um único mecanismo de persistência, o custo de trocar o framework JPA seria elevado de qualquer forma, e o overhead de boilerplate da separação formal não se justifica neste escopo.

### JPA Specifications — Consultas Dinâmicas e Compostas

As classes `TicketSpecification` e `UserSpecification` implementam o padrão `Specification` do Spring Data JPA, que permite compor predicados de consulta de forma modular e segura em tempo de compilação.

**Abordagens disponíveis e comparação:**

| Abordagem | Como funciona | Prós | Contras |
|-----------|---------------|------|---------|
| **Specification** *(escolha adotada)* | Predicados compostos via `and()`/`or()`; `null` é ignorado automaticamente | Composição limpa, type-safe, filtros opcionais sem explosão de métodos | Curva de aprendizado inicial |
| **Derived query methods** | `findByStatusAndPriorityAndTenantId(...)` | Zero boilerplate para queries fixas | Impossível tornar parâmetros opcionais sem criar N métodos para cada combinação de filtros |
| **`@Query` com JPQL** | `@Query("SELECT t FROM Ticket t WHERE ...")` | Controle total do SQL/JPQL | Query estática por método; concatenação dinâmica é frágil, verbosa e propensa a erros |
| **Filtro em memória** | `findAll()` + `stream().filter(...)` | Simplicidade extrema | Carrega toda a tabela do banco; inaceitável para qualquer volume real de dados |
| **QueryDSL** | Geração de Q-types em compile-time + predicados fluentes | Mais expressivo que Specification | Passo extra no build (APT), dependência adicional, maior complexidade de configuração |

**Ganhos concretos no contexto multi-tenant:**

- O predicado `forCurrentTenant()` age como um filtro base obrigatório, sempre composto em qualquer consulta — garantindo isolamento de dados de forma centralizada, sem que cada service precise se lembrar de filtrar pelo tenant.
- O `orderByPriorityDesc()` no `TicketSpecification` ilustra um caso avançado: ordenação por peso numérico derivado de enum (`CRITICAL=4 > HIGH=3 > MEDIUM=2 > LOW=1`) via `CASE WHEN` no `CriteriaBuilder`, impossível de expressar com derived methods.
- Todos os filtros (status, prioridade, agente, categoria, intervalo de datas) são opcionais — quando `null`, a spec é ignorada pelo `Specification.where()`, produzindo exatamente a query necessária sem código condicional no service.

### Processamento Assíncrono com @Async

O documento de requisitos do desafio sugere explicitamente `@Async` ou uma fila simples como mecanismo de processamento assíncrono. A escolha por `@Async` é a mais adequada para este contexto pelos seguintes motivos:

**Monólito em container único.** A API é uma aplicação Spring Boot rodando num único processo e num único container Docker. Não há microserviços, não há comunicação entre serviços distintos, não há necessidade de durabilidade de mensagens entre processos. Introduzir um broker como Kafka ou RabbitMQ acrescentaria dependências externas, complexidade operacional (cluster, tópicos, grupos de consumidores, gestão de offsets) e overhead de configuração incompatíveis com o escopo do projeto.

**Operações internas de baixo volume.** As tarefas assíncronas — criar `ApprovalRequest` automaticamente para tickets `CRITICAL` e enviar notificações por e-mail — são operações de suporte com impacto contido. Uma falha não deve bloquear a resposta HTTP ao cliente, mas também não exige garantias de entrega persistida entre reinicializações do processo. O `@Retryable` com backoff exponencial cobre os casos de falha transiente.

**Propagação de contexto.** O principal risco do `@Async` no contexto multi-tenant — o `TenantContext` (armazenado em `ThreadLocal`) não ser herdado automaticamente por threads filhas — é resolvido pelo `TaskDecorator` personalizado no `AsyncConfig`. Ele captura `tenantId` e `userId` do thread HTTP no momento do despacho e os injeta no thread assíncrono antes da execução, garantindo que queries disparadas no contexto async também apliquem o isolamento correto de tenant.

### Estratégia Multi-Tenant — Coluna Discriminadora

Existem três abordagens clássicas para multi-tenancy em banco de dados relacional:

| Abordagem | Isolamento | Complexidade operacional | Escalabilidade |
|-----------|-----------|--------------------------|----------------|
| **Coluna discriminadora** *(escolha adotada)* | Lógico (`tenant_id`) | Baixa — um schema, uma migration | Alta — novo tenant = um `INSERT` |
| **Schema por tenant** | Médio — schemas isolados no mesmo banco | Alta — Flyway roda N vezes, pool de conexões complexo | Média — requer criação de schema + migration a cada novo tenant |
| **Banco por tenant** | Máximo — databases totalmente separados | Muito alta — datasource dinâmico, um pool por tenant, N migrações | Baixa — inviável para volumes maiores de tenants |

**Por que a coluna discriminadora é a melhor escolha aqui:**

- **Simplicidade operacional**: uma única instância do banco, um único Flyway migration, um único pool HikariCP. Adicionar um novo tenant é apenas um `INSERT` na tabela `tenants`, sem provisionamento de infraestrutura.
- **Migrations limpas**: `V1__init.sql` cria todo o schema de uma vez. Com schema por tenant, cada novo tenant exigiria executar todas as migrations no novo schema, ou um mecanismo de Flyway multi-schema que adiciona complexidade considerável.
- **Escalonamento horizontal da aplicação**: a API é stateless e pode rodar com múltiplas réplicas sem nenhuma configuração adicional de roteamento de datasource.
- **Isolamento centralizado e testável**: o `TenantContext` + `Specification.forCurrentTenant()` garantem que o filtro de tenant seja aplicado de forma uniforme em todas as queries, sem depender de cada desenvolvedor lembrar de adicionar o filtro manualmente.
- **Escopo do sistema**: a aplicação não lida com dados que exijam isolamento físico regulatório (ex.: saúde, finanças reguladas). O isolamento lógico é suficiente, auditável e adequado ao volume esperado.

### Flyway em vez de Liquibase

Ambas as ferramentas resolvem o mesmo problema de versionamento de schema. A escolha por Flyway se baseia em maior familiaridade com a ferramenta e na preferência por migrations em SQL puro:

- **SQL legível e sem abstração**: as migrations são arquivos `.sql` versionados (`V1__init.sql`), inspecionáveis e executáveis diretamente no banco em situações de emergência, sem conhecer nenhuma DSL adicional. O Liquibase usa changesets em XML, YAML ou JSON — uma camada a mais para expressar o mesmo SQL.
- **Suporte nativo ao PostgreSQL**: sem adaptadores intermediários, o SQL da migration é idêntico ao que seria executado no banco diretamente, incluindo tipos específicos do PostgreSQL como `jsonb`.
- **Menor footprint**: a dependência do Flyway é mais enxuta. O Liquibase tem vantagens reais quando o projeto exige rollback automatizado de migrations ou portabilidade cross-database — cenários que não se aplicam aqui.

---

## Como Rodar

### Pré-requisitos

- Docker + Docker Compose
- Java 17+ (só para rodar local sem Docker)
- Maven 3.9+ (só para rodar local sem Docker)

### Com Docker (recomendado)

```bash
# 1. Clone o repositório
git clone <repo-url>
cd tickets

# 2. Sobe a aplicação + PostgreSQL
docker-compose up --build

# 3. Aguarde as migrations do Flyway executarem
# 4. Acesse o Swagger
open http://localhost:8082/swagger-ui.html
```

### Local (sem Docker)

```bash
# 1. Suba apenas o PostgreSQL
docker-compose up postgres

# 2. Build e run
mvn clean package -DskipTests
java -jar target/tickets-1.0.0.jar
```

---

## Stack

| Camada | Tecnologia |
|--------|-----------|
| Linguagem | Java 17 |
| Framework | Spring Boot 3.2 |
| Segurança | Spring Security 6 + JWT (JJWT) |
| Persistência | Spring Data JPA + PostgreSQL 15 |
| Migrations | Flyway (SQL puro) |
| Build | Maven |
| Mapeamento | MapStruct |
| Boilerplate | Lombok |
| Testes | JUnit 5 + Mockito + Testcontainers |
| Docs | SpringDoc OpenAPI 3 (Swagger UI) |
| Infraestrutura | Docker + Docker Compose |

---

## Arquitetura

Clean Architecture com 4 camadas:

```
src/main/java/com/company/tickets/
├── domain/           # Entidades, enums, interfaces de repositório
├── application/      # Services, casos de uso, processamento async
├── infrastructure/   # JPA, Security, Storage, Config (implementações concretas)
└── presentation/     # Controllers REST, DTOs, Exception handlers
```

**Multi-tenancy**: Row-Level com `tenant_id` em todas as tabelas. O `TenantContext` (ThreadLocal) é populado pelo `JwtAuthFilter` a cada requisição, garantindo que todas as queries filtrem pelo tenant do usuário logado.

**Processamento assíncrono**: `@Async` com pool dedicado que propaga o `TenantContext` via `TaskDecorator`. Retries automáticos com `@Retryable` (backoff exponencial).

---

## Documentação da API (Swagger)

A API é documentada automaticamente com **SpringDoc OpenAPI 3 (Swagger UI)**.

### Acessando o Swagger UI

Com a aplicação rodando, abra no navegador:

```
http://localhost:8082/swagger-ui.html
```

A interface lista todos os endpoints agrupados por controller, com exemplos de request/response.

### Autenticando no Swagger

Todos os endpoints (exceto `/api/v1/auth/**`) exigem um JWT válido. Siga os passos:

**1. Faça login**

Execute `POST /api/v1/auth/login` diretamente no Swagger UI com um dos usuários padrão:

```json
{
  "email": "admin@acme.com",
  "password": "password",
  "subdomain": "acme"
}
```

**2. Copie o `accessToken`**

A resposta retorna:
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "refreshToken": "..."
}
```

**3. Clique em "Authorize"**

No topo direito da página do Swagger, clique no botão **Authorize** (ícone de cadeado).
Cole **apenas o valor** do `accessToken` no campo `bearerAuth` (sem o prefixo `Bearer`).

**4. Clique em "Authorize" novamente e feche o modal**

A partir daí todas as requisições enviadas pelo Swagger UI já incluem o header `Authorization: Bearer <token>`.

> O token de acesso expira em **15 minutos**. Se receber `401 Unauthorized`, repita o processo a partir do passo 1 ou use `POST /api/v1/auth/refresh-token` para renová-lo.

### URLs alternativas

| Recurso | URL |
|---------|-----|
| Swagger UI | `http://localhost:8082/swagger-ui.html` |
| OpenAPI JSON | `http://localhost:8082/api-docs` |

---

## Endpoints Principais

| Método | Endpoint | Descrição |
|--------|----------|-----------|
| POST | `/api/v1/auth/login` | Login |
| POST | `/api/v1/auth/refresh-token` | Renovar token |
| POST | `/api/v1/auth/forgot-password` | Solicitar reset |
| POST | `/api/v1/auth/reset-password` | Resetar senha |
| POST | `/api/v1/auth/change-password` | Alterar senha |
| GET | `/api/v1/users` | Listar usuários (ADMIN) |
| POST | `/api/v1/users` | Criar usuário |
| POST | `/api/v1/users/import` | Importar CSV |
| GET | `/api/v1/tickets` | Listar tickets |
| POST | `/api/v1/tickets` | Criar ticket |
| GET | `/api/v1/my/tickets` | Meus tickets (CUSTOMER) |
| POST | `/api/v1/tickets/{id}/assign` | Atribuir agente |
| POST | `/api/v1/tickets/{id}/resolve` | Resolver |
| POST | `/api/v1/tickets/{id}/close` | Fechar |
| POST | `/api/v1/tickets/{id}/reopen` | Reabrir |
| POST | `/api/v1/tickets/{id}/attachments` | Upload de arquivo |
| GET | `/api/v1/approvals` | Fila de aprovação |
| POST | `/api/v1/approvals/{id}/approve` | Aprovar (MANAGER) |
| POST | `/api/v1/approvals/{id}/reject` | Rejeitar (MANAGER) |
| GET | `/api/v1/dashboard/summary` | Dashboard |
| GET | `/api/v1/notifications` | Notificações |

---

## Usuários Padrão (seed)

| Email | Senha | Role | Tenant |
|-------|-------|------|--------|
| superadmin@tickets.com | password | SUPER_ADMIN | acme |
| admin@acme.com | password | ADMIN | acme |
| agent@acme.com | password | AGENT | acme |
| manager@acme.com | password | MANAGER | acme |
| customer@acme.com | password | CUSTOMER | acme |

**Subdomain para login**: `acme`

> A senha do seed é `password`. O hash BCrypt no SQL corresponde a essa senha.

---

## Testes

```bash
# Todos os testes (unit + integration com Testcontainers)
mvn test

# Apenas unit tests
mvn test -Dgroups="unit"

# Relatório de cobertura (mínimo 70%)
mvn verify
open target/site/jacoco/index.html
```

### Estrutura de testes

- **Unit** (`unit/`): Mockito, sem contexto Spring — rápidos. Cobrem services, status transitions, JWT.
- **Integration** (`integration/`): `@SpringBootTest` + Testcontainers (PostgreSQL real) + MockMvc. Testam controllers completos com banco real, Flyway e isolamento de tenant.

---

## CSV de Importação

Formato esperado (`users.csv`):

```csv
name,email,password,phone,cpf,role
João Silva,joao@acme.com,Senha@123,11999999999,123.456.789-00,CUSTOMER
Maria Santos,maria@acme.com,Senha@123,,,AGENT
```

---

## Variáveis de Ambiente

| Variável | Padrão | Descrição |
|----------|--------|-----------|
| `DB_URL` | `jdbc:postgresql://localhost:5432/tickets` | URL do banco |
| `DB_USERNAME` | `tickets` | Usuário do banco |
| `DB_PASSWORD` | `tickets` | Senha do banco |
| `JWT_SECRET` | (valor padrão) | Chave de 256 bits para JWT |
| `UPLOAD_DIR` | `./uploads` | Diretório de uploads |