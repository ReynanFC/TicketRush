# 🎟️ TicketRush

[![Java CI](https://github.com/ReynanFC/TicketRush/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/ReynanFC/TicketRush/actions/workflows/ci.yml)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3-7F52FF?logo=kotlin&logoColor=white)
![Java](https://img.shields.io/badge/Java-25-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Testcontainers-4169E1?logo=postgresql&logoColor=white)

Plataforma de venda de ingressos para eventos, feita para aguentar o pior momento de uma bilheteria: **a abertura das vendas**, quando milhares de pessoas disputam os mesmos ingressos ao mesmo tempo.

> **Regra de ouro:** nunca vender mais ingressos do que existem, nem sob concorrência pesada.

---

## Sumário

- [Propósito](#propósito)
- [O problema](#o-problema)
- [Roadmap](#roadmap)
- [Arquitetura](#arquitetura)
- [Destaques técnicos](#destaques-técnicos)
- [Stack](#stack)
- [Como rodar](#como-rodar)
- [API](#api)
- [Documentação](#documentação)

---

## Propósito

O TicketRush é um **projeto de estudo de backend** com cara de produto real. A meta é sair de um monólito simples e chegar a um sistema distribuído, passando pelos problemas que aparecem em sistemas de verdade:

- **concorrência:** lost update, locks e deadlock;
- **consistência:** transações, eventos entre módulos, outbox e saga;
- **arquitetura:** hexagonal, monólito modular e, no fim, microsserviços com RabbitMQ.

Cada decisão importante é registrada num [ADR](docs/adr), com o contexto, as alternativas consideradas e as consequências.

## O problema

Um show grande abre as vendas às 10h. Às 10h00min01s, milhares de requisições tentam reservar o mesmo lote.

Sem cuidado, duas requisições leem "restam 10", as duas reservam, e as duas gravam "restam 9". A segunda apaga a primeira sem perceber (**lost update**), e o sistema vende ingresso que não existe. O TicketRush trata isso no banco, com lock pessimista e restrições de integridade, e prova com um [teste de concorrência](src/test/kotlin/com/reynanfc/ticketrush/inventory/ReserveTicketsConcurrencyTest.kt): **50 compradores disputam ao mesmo tempo um lote de 10 ingressos**, e o teste exige exatamente 10 reservas, 40 recusas e o estoque zerado.

## Roadmap

| # | Passo | Status |
|---|---|---|
| 1 | **Setup:** Spring Boot, Gradle Kotlin DSL, Postgres, Flyway, Testcontainers, CI no GitHub Actions | ✅ |
| 2 | **Catálogo:** eventos, setores e lotes em arquitetura hexagonal | ✅ |
| 3 | **Reserva:** estoque por lote, lock pessimista e teste de concorrência | ✅ |
| 4 | **Pedido:** máquina de estados, com expiração da reserva em 10 minutos | 🚧 |
| 5 | **Mensageria:** Spring events → outbox → RabbitMQ, ainda no monólito | ⏳ |
| 6 | **Microsserviços:** extração dos módulos, saga orquestrada pelo pedido | ⏳ |
| 7 | **Rateio:** plataforma de pagamentos com split, em outro repositório | ⏳ |

O destino final (7 microsserviços, filas, diagramas de sequência e modelo de dados) está desenhado em [MODELAGEM.md](docs/MODELAGEM.md).

## Arquitetura

Hoje o TicketRush é um **monólito modular**: um único deploy, mas com módulos isolados que só se comunicam por contratos explícitos. Cada módulo segue a **arquitetura hexagonal** (portas e adaptadores): o domínio não conhece Spring, JPA nem HTTP.

```mermaid
flowchart LR
    client(["Cliente HTTP"])

    subgraph catalog["catalog"]
        cWeb["EventController"]
        cCore["domínio + casos de uso<br/><i>Event, Sector, Lot</i>"]
        cNotifier["SpringEventPublishedNotifier"]
    end

    subgraph inventory["inventory"]
        iListener["CatalogEventPublishedListener"]
        iWeb["ReservationController"]
        iCore["domínio + casos de uso<br/><i>LotStock, Reservation</i>"]
    end

    db[("PostgreSQL")]

    client --> cWeb --> cCore
    client --> iWeb --> iCore
    cCore -->|"porta EventPublishedNotifier"| cNotifier
    cNotifier -.->|"CatalogEventPublished"| iListener --> iCore
    cCore --> db
    iCore -->|"SELECT ... FOR UPDATE"| db
```

- **catalog:** o organizador cria o evento, os setores e os lotes, e publica. Depois de publicado, o evento fica congelado.
- **inventory:** o estoque de cada lote e as reservas. O estoque nasce quando o evento é publicado, a partir de um **evento de integração** que leva só dados simples, nunca classes do domínio.
- Um módulo só importa o pacote `api` do outro. É isso que deixa a extração para microsserviços (passo 6) quase só uma questão de mover código.

<details>
<summary><b>Estrutura de pacotes de um módulo</b></summary>

```
inventory/
├── domain/              # regras de negócio, sem Spring
│   ├── model/           # LotStock, Reservation
│   ├── enums/
│   └── exception/       # exceções sealed, mapeadas para HTTP no adapter
├── application/
│   ├── port/in/         # casos de uso (interfaces) e commands
│   ├── port/out/        # o que o core precisa do mundo (repositórios)
│   └── service/         # implementação dos casos de uso
├── adapter/
│   ├── in/web/          # controllers, DTOs, mappers, exception handler
│   ├── in/event/        # listeners de eventos de outros módulos
│   └── out/persistence/ # JPA, entidades, mappers
└── config/              # monta os beans e as transações
```

</details>

## Destaques técnicos

| Tema | Decisão | Onde |
|---|---|---|
| **Overselling** | Lock pessimista (`SELECT ... FOR UPDATE`, com timeout de 3 s) na linha do estoque durante a reserva | [ADR 0004](docs/adr/0004-pessimistic-lock-for-stock.md) |
| **Deadlock** | Com vários lotes no mesmo pedido, os locks são pegos sempre em ordem de `lotId`, o que impede a espera circular | [ADR 0005](docs/adr/0005-multi-lot-reservation.md) |
| **Edição concorrente** | Lock otimista (`@Version` com `OPTIMISTIC_FORCE_INCREMENT`) no aggregate `Event`; um conflito vira 409 | `catalog` |
| **Tamanho do lock** | Estoque num módulo separado do catálogo: a disputa acontece só entre quem quer o mesmo lote, não no evento inteiro | [ADR 0003](docs/adr/0003-inventory-module.md) |
| **Defesa em profundidade** | O back valida primeiro (erro claro e cedo); `UNIQUE (order_id, lot_id)` no banco é a última camada | [ADR 0005](docs/adr/0005-multi-lot-reservation.md) |
| **Transações** | Uma transação por caso de uso, via decorator com `TransactionTemplate`: o service continua sem Spring | `config/` |
| **Tudo ou nada entre módulos** | O listener do inventory é síncrono e roda na transação do `publish`: se o estoque falhar, o evento continua `DRAFT` | [ADR 0003](docs/adr/0003-inventory-module.md) |
| **Erros HTTP** | Handler genérico em `shared` e um por módulo, com `when` exaustivo sobre exceções sealed; timeout do lock → `503` + `Retry-After` | `adapter/in/web` |
| **Threads** | Virtual threads do Java 25 em vez de coroutines | [ADR 0002](docs/adr/0002-virtual-threads-instead-of-coroutines.md) |

### Testes

- **Domínio e casos de uso:** testes unitários com fakes em memória, sem Spring e sem banco.
- **Web:** `@WebMvcTest` com os casos de uso mockados; valida status, corpo e headers.
- **Persistência e integração:** PostgreSQL real com **Testcontainers**, incluindo a transação ponta a ponta entre os módulos.
- **Concorrência:** threads liberadas ao mesmo tempo com `CountDownLatch`. Um caso prova que não há overselling (50 compradores, 10 ingressos); outro, que pedidos com os mesmos lotes em ordem invertida não entram em deadlock.

## Stack

| | |
|---|---|
| **Linguagem** | Kotlin 2.3 · Java 25 (virtual threads) |
| **Framework** | Spring Boot 4.1 (Web MVC, Data JPA, Validation) |
| **Banco** | PostgreSQL · Flyway (migrations) |
| **Testes** | JUnit 5 · Mockito · Testcontainers |
| **Documentação da API** | springdoc-openapi (Swagger UI) |
| **Build e CI** | Gradle Kotlin DSL · GitHub Actions |
| **Próximos passos** | RabbitMQ · Docker Compose com vários serviços · Nginx |

## Como rodar

**Pré-requisitos:** JDK 25 e Docker.

```bash
# 1. Variáveis de ambiente (copie e ajuste se quiser)
cp .env.example .env

# 2. Banco de dados
docker compose up -d

# 3. Aplicação
./gradlew bootRun
```

A documentação interativa da API fica em `http://localhost:8080/swagger-ui.html`.

**Testes** (sobem um PostgreSQL próprio com Testcontainers, então o Docker precisa estar rodando):

```bash
./gradlew test
```

## API

| Método | Rota | O que faz |
|---|---|---|
| `POST` | `/events` | Cria um evento em `DRAFT` |
| `POST` | `/events/{eventId}/sectors` | Adiciona um setor |
| `POST` | `/events/{eventId}/sectors/{sectorId}/lots` | Adiciona um lote ao setor |
| `POST` | `/events/{eventId}/publish` | Publica o evento e cria o estoque de cada lote |
| `POST` | `/orders` | Cria o pedido e segura os ingressos por 10 minutos (`AWAITING_PAYMENT`), ou registra `REJECTED` sem estoque |
| `GET` | `/orders/{orderId}` | Consulta o pedido |
| `POST` | `/orders/{orderId}/pay` | Pagamento fake: `PAID` e confirma as reservas |
| `POST` | `/orders/{orderId}/cancel` | Cancela antes de pagar: `CANCELLED` e devolve os ingressos |

Os erros seguem um formato único (`timestamp`, `status`, `error`, `message`, `path`), e os de validação listam todos os campos inválidos de uma vez.

## Documentação

| Documento | Conteúdo |
|---|---|
| [MODELAGEM.md](docs/MODELAGEM.md) | Arquitetura final: casos de uso, microsserviços, filas, máquinas de estado, sequências, classes e tabelas |
| [docs/adr](docs/adr) | Decisões de arquitetura, com contexto e alternativas |
| [LEARNING.md](docs/LEARNING.md) | Caderno de estudo: decisões e conceitos de cada passo |
| [Rateio](docs/rateio/REQUISITOS.md) | Requisitos da plataforma de pagamentos com split (passo 7) |

---

Feito por **Reynan** ([@ReynanFC](https://github.com/ReynanFC)).
