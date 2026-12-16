# Caderno de estudo

> O que fazer está nas **issues** do GitHub, agrupadas por milestone (um por passo do roadmap):
> `gh issue list --milestone "Passo 3 — Reserva"`. Pontos de atenção têm a label `tech-debt`.
>
> Este arquivo guarda o que não "fecha": estrutura, decisões tomadas e conceitos aprendidos. Decisões grandes viram ADR em `docs/adr/`.

# Passo 2 — Catálogo

## Feito

### Estrutura de pacotes (`catalog/`)

```
domain/
  model/       Event (aggregate root), Sector, Lot
  enums/       EventStatus
  exception/   CatalogException (sealed) + uma exceção por regra (inclui EventNotFound, SectorNotFound)
application/
  port/in/command/   CreateEventCommand, AddSectorCommand, AddLotCommand, PublishEventCommand
  port/in/usecase/   CreateEventUseCase, AddSectorUseCase, AddLotUseCase, PublishEventUseCase
  port/out/          EventRepository (save, findById)
  service/           um *Service por caso de uso, recebendo EventRepository no construtor (com logs SLF4J)
adapter/
  in/web/
    EventController             implementa EventControllerDocs; DTO -> mapper -> use case -> mapper -> ResponseEntity
    docs/            EventControllerDocs — anotações do Swagger (springdoc), fora do controller
    dto/request/     *RequestDTO com Bean Validation (@field:...) e @Schema
    dto/response/    *ResponseDTO (status é String, não o enum do domínio)
    dto/error/       ErrorResponseDTO, ValidationErrorResponseDTO (+ FieldErrorDTO)
    exception/       CatalogExceptionHandler (@RestControllerAdvice)
    mapper/          EventWebMapper — toCommand (request -> command) e toResponse (domínio -> response)
  out/persistence/
    entity/          EventEntity, SectorEntity, LotEntity (@OneToMany unidirecional + @JoinColumn)
    mapper/          EventPersistenceMapper — domínio ↔ entity (volta usa restore)
    repository/      SpringDataEventRepository — JpaRepository<EventEntity, UUID>, interno ao adapter
    JpaEventRepository          @Repository, implementa a porta EventRepository (o adapter em si)
config/
  CatalogConfiguration          @Bean de cada use case (devolve a interface)
```

Fora do `catalog/`: `config/OpenApiConfiguration` (título e convenções da API no Swagger UI, `/swagger-ui.html`).

### API

| Método | Rota | Sucesso | Erros |
|---|---|---|---|
| `POST` | `/events` | 201 + `Location` | 400 |
| `POST` | `/events/{eventId}/sectors` | 201 + `Location` | 400, 404, 422 |
| `POST` | `/events/{eventId}/sectors/{sectorId}/lots` | 201 + `Location` | 400, 404, 422 |
| `POST` | `/events/{eventId}/publish` | 200 | 404, 422 |

Erros no `CatalogExceptionHandler`: `CatalogException` -> `when` exaustivo (404 not found, 422 o resto); `@Valid`, JSON ilegível e UUID inválido na URL -> 400 com `fieldErrors`; `IllegalArgumentException` (require do domínio) -> 400; erros do Spring (405, 415) mantêm o status; resto -> 500 com stack trace só no log.

Testes: `domain/model/` (domínio), `application/service/` (casos de uso com fake), `adapter/out/persistence/JpaEventRepositoryTest` (Postgres real, sem transação de teste), `adapter/in/web/EventControllerTest` (`@WebMvcTest`, use cases mockados: status, `Location`, corpo e tradução de erros; fixtures dos requests em `fixtures/web/`), `TicketRushApplicationTests` (fluxo completo via Spring), `fakes/InMemoryEventRepository`, `fixtures/`.

### Regras do domínio

| Classe | Regras |
|---|---|
| `Lot` | Janela de venda `[startsAt, endsAt)`, `isOnSaleAt(moment)`, `overlaps(other)`. |
| `Sector` | `internal fun addLot`: rejeita `sortOrder` repetido e janelas sobrepostas. `restore(id, name, lots)`. |
| `Event` | `status` com `private set`. `addSector` e `addLot(sectorId, lot)` só em DRAFT. `publish()` exige setores e lotes. `restore(...)` recria um evento existente (ex.: PUBLISHED). |

### Decisões tomadas

- `Lot.quantity` continua `var` (escolha do Reynan).
- Validação de entrada (`init`) usa `require` → `IllegalArgumentException`. Regras de negócio usam exceções próprias com `if` + `throw`.
- Lotes entram **pelo aggregate root** (`event.addLot`), e `Sector.addLot` é `internal`.
- Command = dados + "endereço" (`eventId`, `sectorId`). Não tem `id` nem `status`: quem decide é o domínio.
- **Reconstituição:** factory `restore` no `companion object` (acessa `private`). Rejeitadas: status no construtor (abre brecha), `@Entity` no domínio (quebra o hexagonal), reflection (frágil).
- **JPA** no adapter, com entidades separadas do domínio. `ddl-auto: validate` confere as entidades contra a V1.
- Services **sem `@Service`**: ligados via `CatalogConfiguration`, fora do core.
- Core (`domain` + `application`) não importa nada de `org.springframework`.
- A V1 foi editada porque ainda não chegou na `main`. Depois do merge, toda mudança vira V2.
- DTOs com sufixo `DTO` (preferência do Reynan). Mapeamento fora do controller, em `EventWebMapper`.
- Erros com DTO próprio (`ErrorResponseDTO`/`ValidationErrorResponseDTO`), não `ProblemDetail`.
- `endsAt > startsAt` fica no domínio (`require` no `Lot`), não no DTO: regra entre campos, já garantida lá.
- Logs: `DEBUG` na entrada do service, `INFO` depois do `save`; recusas logadas uma vez no handler (`WARN`), não com try/catch nos services. SLF4J no core é aceito (fachada, não framework).
- Testes do controller mockam os use cases e forçam as exceções com `willThrow`: testam só a tradução para HTTP. A regra em si é testada no domínio (ex.: overlap no `SectorTest`); o fluxo ponta a ponta fica para um teste de integração.
- **Virtual threads, não coroutines** (ADR 0002): JDBC é bloqueante, então `suspend` não traria ganho. Java 25 para evitar *pinning* em `synchronized`. Pool do Hikari fica em 10 até medir no passo 3.
- **Lote termina antes do início do evento** (decidido em 2026-11-11, issue #10): `lot.endsAt < event.startsAt`, igualdade recusada. A conta fica no `Event.addLot` (só ele conhece o `startsAt`), lançando `LotEndsTooLateException` (422). Não vira `CHECK` no banco (envolve duas tabelas).
- **Fluxo de branches:** `feat/...` / `chore/...` → PR para a `develop` (pipeline só de testes) → `main` só quando o passo estiver pronto.

## Conceitos vistos nesta etapa

Sessões anteriores: função pura, intervalo semiaberto, testes de borda, AAA, `@Nested`, `@ParameterizedTest`, fixtures, lifecycle do JUnit, backing property, `private set`, aggregate root, `sealed class`, `require` vs `if` + `throw`, `firstOrNull { }?.let { }`, *Tell, Don't Ask*.

Sessão de 2026-11-09:
- **Hexagonal:** port = interface na fronteira do core. **IN** = o que o core oferece (use case, implementado pelo core, chamado de fora). **OUT** = o que o core precisa (repository, implementado de fora, chamado pelo core). O core define as duas.
- **Use case:** orquestra (buscar → domínio age → salvar), sem regra de negócio. Lista oficial do que o sistema faz; reaproveitável por vários adapters de entrada.
- Inversão × injeção de dependência, command object, repository, fake em memória (e seu limite).
- Reconstituição de aggregate (`restore` em `companion object`); por que mapper (MapStruct) não "pula" `private set` e reflection (Hibernate/Jackson) pula.
- JPA em Kotlin: `plugin.jpa` / `allOpen`, não usar `data class`, `@OneToMany` unidirecional, `cascade` + `orphanRemoval`, `Optional` → `?`.
- `@Transactional(readOnly = true)` e `LazyInitializationException` com `open-in-view: false`.
- Testcontainers + `@ServiceConnection`; `@DataJpaTest` × `@SpringBootTest`; `Propagation.NOT_SUPPORTED` para o teste se comportar como produção.
- `@Configuration` + `@Bean` para ligar o core no Spring sem anotar o core.
- Kotlin: Elvis `?:` com `throw`, `internal`, function reference (`::toDomain`).
- Git: cada commit deve compilar sozinho. TDD com `TODO()` (vermelho → verde).

Sessão de 2026-11-10:
- `@WebMvcTest`: slice só da web, use cases como `@MockitoBean`. `given(...).willReturn` / `willThrow`, `verifyNoInteractions`.
- A nulidade do Kotlin vale em compilação: JSON sem campo obrigatório falha no Jackson (antes do `@Valid`), e um mock do Mockito pode devolver `null` num tipo não nulo quando o stub não casa (`equals` do command).
- `jsonPath` compara tipos: `UUID`/`Instant` precisam de `toString()`. `doesNotExist()` passa com campo ausente ou `null`.
- Cada camada de teste responde uma pergunta: domínio (regra), service (orquestração), controller (tradução HTTP), integração (tudo junto).
- Virtual threads × coroutines, *pinning*, pool de conexões (HikariCP) e por que pool maior não é mais rápido.
- Concorrência: coroutines/threads **geram** concorrência (testes); o banco (locks, update condicional) **protege** a regra.

# Passo 3 — Reserva

### Decisões tomadas

- **Módulo `inventory/` separado** (ADR 0003, issue #11). Referência ao lote só por `lotId`; o `LotStock` guarda a própria cópia (`total`, `available`). Sem imports entre os domínios.
- **O estoque nasce no `publish()`**: antes nada está à venda, depois os lotes estão congelados (`ensureDraft`).
- **Comunicação por evento de integração do Spring**, via porta de saída no catalog (o core não conhece o Spring). Listener `@EventListener` síncrono, na mesma transação. O #18 (transação no use case) virou pré-requisito.
- **Lock pessimista** (ADR 0004, #16): `SELECT ... FOR UPDATE` em `findByLotIdForReservation`, timeout de 3 s, `Propagation.MANDATORY`. A porta fala da intenção, não do lock. Otimista fica para edição de eventos; `UPDATE` condicional é o próximo passo se a fila virar gargalo. Sem a porta `StockGuard` por enquanto.
- **Transação do caso de uso via decorator** (`TransactionalReserveTicketsUseCase` + `TransactionTemplate`), em `config/`: o service continua sem Spring.
- **Vários lotes por pedido** (ADR 0005, #21): setores do mesmo evento, cada setor uma vez (quantidade somada), no máximo 4 ingressos. "Mesmo evento" e o limite de 4 são regras do `Order` (passo 4); o `LotStock` não tem `eventId`. Reserva tudo ou nada, em duas fases, com locks em ordem de `lotId`.
- **`UNIQUE (order_id, lot_id)`** como última camada; o back recusa `lotId` repetido antes (no `init` do command).
- **Uma transação por caso de uso do catalog** (#18): `TransactionTemplate` em cada bean do `CatalogConfiguration` (object expression). Lock otimista no `Event`: `@Version` no `EventEntity` (V3), a versão viaja pelo domínio via `restore`, e `OPTIMISTIC_FORCE_INCREMENT` sobe a versão mesmo quando só um setor ou lote mudou. Conflito → 409, sem retry: o cliente recarrega.
- **Estoque criado no publish** (#19): `PublishEventService` → porta `EventPublishedNotifier` → `SpringEventPublishedNotifier` publica `CatalogEventPublished` (em `catalog/api/event`, o único pacote que outro módulo importa) → `CatalogEventPublishedListener` (adapter de entrada do inventory) → `CreateLotStocksService`. Um evento por publicação, com todos os lotes; uma mudança depois de publicado seria outro evento (ex.: `CatalogLotAdded`). Falha no estoque = rollback, o evento continua `DRAFT`.
- **Adapter web provisório da reserva** (#17): `POST /reservations` com `orderId` e itens no corpo. No desenho final o inventory não é exposto ao front; sai no passo 4, quando o `POST /orders` assumir.
- **Erros HTTP** (#17): sem estoque → 409 (o pedido é válido, mas conflita com o estado atual); timeout do lock → 503 + `Retry-After` (tente de novo, não é falta de ingresso); pedido repetido (`UNIQUE`) → 409 sem vazar o SQL.
- **Handlers de erro por módulo** (#17, resolveu o #6): o genérico (`@Valid`, JSON inválido, `IllegalArgumentException`, 500) foi para `shared/adapter/in/web` (`GlobalExceptionHandler`, consultado por último). Cada módulo tem o seu, escopado por pacote e consultado antes.
- **Redis fora por enquanto**: o lock pessimista basta. Fica como experimento futuro, medido com teste de carga e registrado em ADR (MODELAGEM.md, seção 2).

## Conceitos vistos nesta etapa

Sessão de 2026-11-12:
- **Bounded context:** o mesmo assunto ("lote") com modelos diferentes por contexto. Catálogo = vitrine (o que está à venda); inventory = contador disputado (quantos restam).
- **Tamanho do aggregate:** o menor conjunto que precisa ficar consistente junto. Estoque dentro do `Event` = lock no evento inteiro (um caixa para o estádio todo).
- **Lost update:** dois leem o mesmo valor, os dois checam, os dois gravam; o segundo apaga o primeiro sem perceber. "Checar e decrementar" precisa ser uma operação atômica.
- Estratégias contra lost update (comparação no #16): UPDATE condicional (`WHERE available >= qty` + linhas afetadas), lock otimista (`@Version`), lock pessimista (`SELECT ... FOR UPDATE`).
- **Evento de integração × domínio:** o contrato entre módulos leva só dados simples; nunca as classes do domínio.
- `@EventListener` (síncrono, mesma transação, falha = rollback de tudo) × `@TransactionalEventListener` (`AFTER_COMMIT`: falha deixa inconsistência; sem transação ativa o listener nem é chamado).
- **Por que a mensageria só no passo 5:** no monólito, uma transação já garante tudo ou nada. RabbitMQ entra quando essa garantia some (outbox no passo 5, saga no passo 6). A porta criada agora troca só de adapter.

Sessão de 2026-11-18:
- **Lost update na prática:** o teste de concorrência falhou primeiro (50 de 50 reservas passaram com 10 ingressos). Em `READ COMMITTED`, cada transação grava um valor válido sozinho, então o `CHECK (available >= 0)` nunca dispara.
- **`SELECT ... FOR UPDATE`:** o lock vale até o fim da transação; quem chega depois espera e lê o valor já atualizado.
- **`Propagation.MANDATORY`:** exige uma transação aberta. Sem ela, o lock sumiria no fim do próprio `find`.
- **Lock timeout** (`jakarta.persistence.lock.timeout`): melhor recusar com erro do que esperar para sempre. Cada comprador na fila segura uma conexão do pool, e virtual thread não resolve isso.
- **Teste de concorrência:** `CountDownLatch` para soltar todos ao mesmo tempo, sem transação de teste (cada thread abre a sua, como uma requisição real).

Sessão de 2026-11-29:
- **`@Transactional` do repositório × do caso de uso:** com `REQUIRED`, cada método abre a própria transação se não houver uma. O caso de uso precisa de várias operações juntas (lock + update + insert), então quem define o tamanho da transação é ele.
- **`TransactionTemplate`:** transação programática (`execute { }` = BEGIN, bloco, COMMIT ou ROLLBACK). Bean criado pelo Spring Boot e ligado ao mesmo `PlatformTransactionManager` dos repositórios, por isso o `REQUIRED` deles entra na transação aberta. Mais explícito que o proxy do `@Transactional`.
- **Decorator:** implementa a mesma interface, embrulha o objeto real e acrescenta um comportamento (aqui, a transação).
- **Bounded context × SRP:** o mesmo raciocínio em escalas diferentes. Uma classe/modelo responde a um único ator (`Lot` ao organizador, `LotStock` aos compradores).
- **Deadlock:** ciclo de espera entre transações que travam as mesmas linhas em ordens diferentes. Prevenção: travar sempre na mesma ordem. Retry é remédio, não prevenção.
- **Duas fases (reservar em memória, salvar depois):** o service fica correto mesmo sem depender da transação (fakes não têm rollback).
- **Defesa em profundidade:** o back valida primeiro (falha cedo, erro claro, log com contexto) e a constraint do banco protege o que escapar. Ex.: lote repetido no mesmo pedido causaria lost update dentro da própria transação; o `UNIQUE (order_id, lot_id)` barra.
- **Dono da regra:** cada regra fica no módulo que ela descreve, mesmo que isso deixe uma pendência até o passo 4.
- Kotlin: `distinctBy`, desestruturação de `Pair` em lambda (`{ (_, reservation) -> }`), `sortedBy`.

Sessão de 2026-11-30:
- **Lock otimista em aggregate:** a mudança num lote fica dois níveis abaixo do `Event`, então o `@Version` sozinho não sobe; `OPTIMISTIC_FORCE_INCREMENT` força. O `flush()` no `save` faz o conflito aparecer dentro do adapter.
- **Spring Data e entidade nova:** com id atribuído pelo domínio, `version == null` é o que diz ao Spring que a entidade é nova (ajuda no #5).
- **Evento no passado** (`CatalogEventPublished`): anuncia um fato que já aconteceu, não um pedido. No monólito chega uma vez; com RabbitMQ (passo 5) pode chegar duas, e o listener vai precisar ser idempotente.
- **A porta recebe o domínio, o adapter converte para o contrato**, igual ao mapper de persistência. O listener é um adapter de entrada, como um controller.
- **Notificar depois do `save`:** na mesma transação tanto faz, mas é a ordem certa quando o adapter virar outbox.
- **A porta não devolve o que não cria:** `save(event)` devolvendo `Event` faria parecer que veio do banco algo que é o mesmo objeto.
- **`@RestControllerAdvice` é global** por padrão. `basePackageClasses` diz para quais controllers ele vale; `@Order` diz qual é consultado primeiro. O Spring usa o primeiro advice que tenha um handler compatível (inclusive por superclasse), e o "mais específico vence" só vale dentro de um mesmo advice. Sem `@Order`, todos empatam em `LOWEST_PRECEDENCE`.
- **`mostSpecificCause`:** desce a cadeia de `cause` até a exceção original (a do driver), útil para o log sem mandar o SQL ao cliente.
- **Mockito + Kotlin:** `any()` devolve `null` e quebra em parâmetro não nulo; passar o command esperado (data class com `equals`).
- **Monólito modular:** o monólito vai até o passo 5; no 6, separar vira quase só mover código, porque as fronteiras (portas, `catalog.api`, eventos) já existem.

# Passo 4 — Pedido

### Decisões tomadas

- **Idempotency-Key no `POST /orders`** (#39): o cliente gera um UUID por intenção de compra e reenvia o mesmo em todo retry (duplo clique, timeout). Mesma chave + mesmos itens devolve o order já criado, **no estado atual** (pode estar PAID, EXPIRED ou REJECTED), sem reservar nem salvar de novo. Mesma chave + outros itens → 422 (`IdempotencyKeyReusedException`): é bug do cliente, e devolver o order antigo esconderia isso.
- **Escopo `(user_id, idempotency_key)`**, não só a chave: a chave vem do cliente, então dois usuários com a mesma chave nunca recebem o order um do outro.
- **`find` + `UNIQUE` (V6)**: o `find` é o caminho rápido do retry comum; a constraint é o árbitro da corrida. Quem perde recebe `DuplicateIdempotencyKeyException` (traduzida no adapter a partir do nome da constraint, para o core não ver Spring), faz rollback junto com a própria reserva e responde com o order do gêmeo.
- **Header, não body**: a chave é sobre a entrega, não sobre a compra (como o `Authorization`). Padrão do draft da IETF e da Stripe; um filtro ou gateway trata qualquer endpoint igual. O core só vê `idempotencyKey: UUID` no command.
- **Replay responde 201**, igual à primeira resposta: para o cliente, um retry é indistinguível da primeira tentativa.
- **Header inválido → 400** sem código novo: ausente ou em branco vira `MissingRequestHeaderException` (Spring); não-UUID vira `MethodArgumentTypeMismatchException` (`GlobalExceptionHandler`). `UUID.fromString` aceita formas curtas (`1-1-1-1-1`); aceito por ora.
- **Fixtures com chave aleatória por padrão**: cada chamada é uma compra nova. Uma chave fixa faria os testes que criam vários orders do mesmo usuário virarem replay sem ninguém perceber.

## Conceitos vistos nesta etapa

Sessão de 2026-12-14:
- **Idempotência:** fazer a operação 1 ou N vezes dá o mesmo resultado. `GET`, `PUT` e `DELETE` são por natureza; `POST` não, e a Idempotency-Key dá essa garantia a ele. O cliente não sabe se o pedido não chegou ou se só a resposta se perdeu, então retry é o certo, e o servidor tem que reconhecer "o mesmo pedido".
- **Check-then-act de novo** (como no passo 3): dois requests simultâneos passam pelo `find` sem achar nada. Só o banco decide (constraint), e o código trata o perdedor.
- **`AFTER_COMMIT` + `REQUIRES_NEW`:** o listener roda no `afterCommit()` da transação anterior, que já fez commit mas ainda está ligada à thread. Com `REQUIRED`, o `save` entraria nela e nunca seria gravado, sem erro nenhum. `REQUIRES_NEW` abre uma transação de verdade. Alternativa: `@Async` (outra thread, sem transação ligada).
- **Hexagonal na prática:** "header" só existe no adapter web. Quando um consumer de fila criar orders (passo 5), ele usa o mesmo use case com a chave que vier na mensagem.
- **Próximo uso:** RabbitMQ entrega *pelo menos uma vez*, então os consumers também vão precisar reconhecer "a mesma mensagem".

# Passo 5 — Eventos e mensageria

### Decisões tomadas

- **Outbox feito à mão, com Spring AMQP** (ADR 0007, #63): o valor principal do Spring Modulith (fronteiras e eventos entre módulos no mesmo processo) some na extração do passo 6. O que sobra dele (registry + `@Externalized`) reenvia só no restart por padrão. O outbox à mão funciona igual antes e depois da extração, e é o que o MODELAGEM.md (seção 6.4) já desenhava.
- **Baseline de carga antes de mudar a arquitetura** (#54): `load-tests/`, resultados em `load-tests/RESULTS.md`. O mesmo script mede os passos 5 e 6.
- **Docker Engine nativo**, não o Docker Desktop: no Desktop os containers rodam numa VM, e `--network host` não alcança a máquina.

## Conceitos vistos nesta etapa

Sessão de 2026-12-14 (k6):
- **Teste de carga × teste de concorrência:** o `OrderConcurrencyTest` responde "está correto?", dentro do processo. O k6 responde "como se comporta?" (latência, throughput, erros, gargalo), contra a aplicação rodando de verdade.
- **Tipos:** smoke (o script funciona?), load, **spike** (a abertura das vendas), stress, soak, breakpoint (onde quebra).
- **Anatomia do script:** `options` (como a carga chega), `setup()` (uma vez antes, como um `@BeforeAll`; o retorno chega em cada iteração), `default function` (o que cada VU faz), `teardown()` (uma vez depois).
- **`check` × `threshold`:** o check só contabiliza; o threshold reprova o teste. **`http_req_failed`** é a regra do k6 (fora de 200–399 = falha), por isso o `expectedStatuses(201, 503)`.
- **Tags** separam a compra das requisições do `setup()`; **`Counter`** conta a distribuição dos resultados.
- **Média engana:** olhar a mediana e o p95/p99, a cauda é onde o usuário reclama.
- **Modelo fechado × aberto:** um VU dispara a próxima requisição quando a anterior termina, então se o sistema fica lento a carga cai sozinha. No modelo aberto (`constant-arrival-rate`) os compradores continuam chegando.
- **Hot row:** todo mundo no mesmo `lot_stock`, o `FOR UPDATE` serializa. **Latência ≈ posição na fila × tempo de cada compra.** Mais instâncias da aplicação não ajudam; o que ajuda é encurtar o tempo com o lock (recusar rápido quem já esgotou, `UPDATE` condicional), dividir a linha (estoque particionado, Redis) ou mudar o que o usuário espera (202 + fila + SSE, fila virtual).
- **Pool × lock:** com 10 conexões, no máximo 10 transações esperam o lock; a fila de verdade é a do Hikari. Por isso o timeout de 3 s do lock não disparou.
- **Medir fora do IDE:** o IntelliJ roda com `-XX:TieredStopAtLevel=1` (sem o JIT otimizador): p95 ~25–35 % pior. JVM fria também: aquecer antes de medir.
- **`List<@Valid Item>`** (type annotation) só chega ao bytecode com `-Xemit-jvm-type-annotations`; sem ela, a validação em cascata para em silêncio (#64).
