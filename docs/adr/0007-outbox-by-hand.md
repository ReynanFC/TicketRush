# 0007. Outbox feito à mão, com Spring AMQP

- **Status:** aceito
- **Data:** 2026-12-14

## Contexto

Hoje os módulos conversam por Spring events, que existem só na memória. O caso mais sensível é a expiração
([ADR 0006](0006-order-module.md), seção 3):

```
inventory: expire() → COMMIT
                         └─ publica ReservationsExpired   (@TransactionalEventListener AFTER_COMMIT)
                              └─ order: AWAITING_PAYMENT → EXPIRED
```

Gravar no banco e avisar outro módulo são **duas escritas em sistemas diferentes**: o banco e a memória (no passo 6,
o banco e o RabbitMQ). Não existe transação que cubra as duas. Esse problema se chama **dual write**:

| Ordem | Se cair no meio |
|---|---|
| Avisa antes do commit | O aviso sai, o commit falha: o order expira um pedido cujas reservas continuam valendo. |
| Avisa depois do commit (o que fazemos hoje) | O commit vale, o aviso some: o estoque volta, mas o pedido fica `AWAITING_PAYMENT` para sempre. |

O ADR 0006 aceitou o segundo risco "até o outbox no passo 5". Este ADR é esse pagamento. O mesmo problema vale para o
`CatalogEventPublished`, que cria o estoque quando um evento é publicado.

O **Transactional Outbox** resolve trocando "gravar e avisar" por "gravar o aviso também": o evento vira uma linha
numa tabela `outbox`, inserida **na mesma transação** do dado. Ou os dois são gravados, ou nenhum. Depois, um processo
separado lê a tabela e publica no broker. O que falta decidir é **quem** implementa isso.

## Decisão

Outbox implementado à mão, com Spring AMQP, seguindo `MODELAGEM.md` (seções 6.4 e 7.1).

### 1. Escrita: na transação do caso de uso

- Tabela `outbox` (`id`, `aggregate_type`, `aggregate_id`, `exchange`, `routing_key`, `payload jsonb`, `status`,
  `attempts`, `created_at`, `sent_at`).
- Porta `OutboxWriter` em `shared/`. O adapter exige uma transação aberta (`Propagation.MANDATORY`): uma linha de
  outbox fora da transação do dado seria o próprio dual write que queremos evitar.

### 2. Envelope

Toda mensagem vai dentro de um `MessageEnvelope`: `messageId`, `type`, `version`, `occurredAt`, `correlationId`,
`causationId`, `producer` e `payload`.

- `messageId` é a chave de deduplicação do consumidor.
- `type` é versionado (`inventory.reservations-expired.v1`). No passo 6 cada serviço faz deploy sozinho, então
  produtor e consumidor precisam conviver com versões diferentes do mesmo evento.

### 3. Publicação: `OutboxRelay`

```
a cada 500 ms:
  SELECT ... WHERE status = 'PENDING' ORDER BY created_at LIMIT n FOR UPDATE SKIP LOCKED
  publica no RabbitMQ (persistent, mandatory)
  espera o publisher confirm
  UPDATE status = 'SENT'
```

- `SKIP LOCKED` permite várias instâncias do relay sem publicar a mesma linha duas vezes ao mesmo tempo (a mesma técnica
  da varredura de expiração do #36).
- A linha só vira `SENT` **depois** do confirm do broker. Sem confirm, ela continua `PENDING` e é tentada de novo.

### 4. Consumo: idempotente

O relay pode publicar e cair antes do `UPDATE`. Na próxima volta, publica de novo. A entrega é **pelo menos uma vez**,
então todo consumidor grava o `messageId` numa tabela de mensagens processadas (inbox), na mesma transação do efeito.
Uma duplicata viola a chave e é descartada (`MODELAGEM.md`, seção 6.3).

### 5. Pensado para a extração

- Uma tabela `outbox` **por serviço**, no banco do próprio serviço. No monolito é uma só, mas nada nela depende de
  outro módulo.
- O código fica em `shared/`, que vira a biblioteca `shared-messaging` no passo 6.

## Alternativas

- **Spring Modulith** (Event Publication Registry + `@Externalized`). Grava os eventos numa tabela e os publica no
  broker com pouca configuração. O valor principal dele, porém, é organizar módulos **dentro de um processo**
  (verificação de fronteiras e eventos entre módulos). No passo 6 cada módulo vira um serviço e esse valor desaparece.
  O que sobra reenvia os eventos pendentes só no restart, por padrão, e o comportamento com várias instâncias fica
  menos claro. Também esconderia o mecanismo que este passo quer ensinar.
- **CDC com Debezium.** Lê o WAL do Postgres e publica as linhas da `outbox` sem polling, com latência menor e sem
  carga extra de `SELECT`. Em troca, exige mais infraestrutura (Kafka Connect ou Debezium Server) e tira o mecanismo
  do código. Fica como evolução possível, se a latência ou o volume pedirem.
- **Continuar com `AFTER_COMMIT` e uma varredura de reconciliação** (procurar pedidos que deveriam ter expirado).
  Corrige o sintoma da expiração, mas cada evento novo precisaria da sua própria varredura, e não ajuda quando o
  broker entrar no passo 6.

## Consequências

**Positivas**

- Dado e evento são gravados juntos: nenhum evento se perde depois de um commit.
- O mesmo código funciona no monolito e depois da extração.
- Cada peça (tabela, relay, confirm, inbox) fica visível e testável.
- O relay é a única peça que fala com o RabbitMQ. Os casos de uso só falam com o banco.

**Negativas**

- Mais código para manter: tabela, relay, envelope e inbox em `shared/`.
- Latência: um evento espera até cerca de 500 ms (o intervalo do relay) para sair.
- A entrega é pelo menos uma vez. **Todo consumidor precisa ser idempotente**, e esquecer isso gera efeitos
  duplicados.
- A ordem só é garantida dentro de uma mesma volta do relay. Com várias instâncias, dois eventos do mesmo agregado
  podem sair fora de ordem, e os consumidores precisam tolerar isso (o `else -> ignore` do ADR 0006 já vai nessa
  direção).
- A tabela `outbox` cresce. Linhas `SENT` precisam de uma limpeza periódica.
- Polling a cada 500 ms gera carga no banco mesmo sem eventos (um índice parcial em `status = 'PENDING'` deixa a
  consulta barata).

## Referências

- [ADR 0006: Módulo `order`](0006-order-module.md)
- `MODELAGEM.md`, seções 3 (topologia do RabbitMQ), 6.3 (consumidor idempotente), 6.4 (Transactional Outbox) e 7.1
  (`shared-messaging`)
- Issues #57 (envelope e tabela), #58 (relay), #60 (inbox)
- [microservices.io: Transactional Outbox](https://microservices.io/patterns/data/transactional-outbox.html)
- [RabbitMQ: Publisher Confirms](https://www.rabbitmq.com/docs/confirms)
