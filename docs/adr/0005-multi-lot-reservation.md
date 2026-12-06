# 0005. Reserva de vários lotes por pedido

- **Status:** aceito
- **Data:** 2026-11-29

## Contexto

A primeira versão da reserva ([ADR 0004](0004-pessimistic-lock-for-stock.md)) tratava **um lote por pedido**: o
`ReserveTicketsCommand` tinha um `lotId` e a V2 tinha `UNIQUE (order_id)` em `reservations`.

O `MODELAGEM.md`, por outro lado, previa um `Order` com até 4 `OrderItem`, cada um com o próprio `lotId`. As duas
coisas se contradiziam: um pedido com Pista e Camarote precisaria de duas reservas, e a segunda quebraria a constraint.

Um detalhe do catálogo limita o problema: `Sector.addLot` recusa lotes com janelas de venda sobrepostas no mesmo setor
(`OverlappingLotWindowException`). Então, em qualquer instante, **cada setor tem no máximo um lote à venda**.

## Decisão

### 1. Regras do pedido

- Um pedido pode ter **vários setores do mesmo evento**. De cada setor entra o lote à venda no momento.
- **Cada setor aparece uma vez**, com a quantidade somada.
- **No máximo 4 ingressos no total** (soma das quantidades, não o número de itens).

### 2. "Mesmo evento" e o limite de 4 são regras do `Order`

Essas regras falam do pedido, não do estoque. O inventory só responde "tem X ingressos neste lote?". Por isso:

- o `LotStock` **não ganha `eventId`** (a coluna `event_id` saiu de `lot_stock` no `MODELAGEM.md`);
- o inventory não confere se o `orderId` existe. Ele o trata como um número de protocolo. No passo 6, `order` e
  `inventory` têm bancos separados, e o inventory nunca vai poder consultar o pedido.

**Até o passo 4 ninguém confere essas regras**, porque o `Order` ainda não existe.

### 3. Reserva tudo ou nada

O `ReserveTicketsCommand` passa a ter `orderId` + `items` (lote e quantidade), e o caso de uso devolve uma reserva por
item. O `ReserveTicketsService` trabalha em duas fases:

1. trava e reserva **todos** os lotes em memória;
2. só salva quando todos deram certo.

O banco já desfaz tudo pelo rollback do `TransactionalReserveTicketsUseCase`. As duas fases deixam o service correto
mesmo sem depender da transação (por exemplo, com os fakes em memória dos testes).

### 4. Locks em ordem de `lotId`

Agora uma transação trava várias linhas de `lot_stock`, e o risco de deadlock previsto no ADR 0004 passa a existir:

```
T1: trava A ──► quer B (espera T2)
T2: trava B ──► quer A (espera T1)   ← ciclo
```

Os itens são ordenados por `lotId` antes dos `SELECT ... FOR UPDATE`. Assim, quem chega depois espera no primeiro lote
sem segurar nada, e o ciclo nunca se forma. O `ReserveTicketsConcurrencyTest` cobre isso com 50 pedidos que trazem os
mesmos dois lotes em ordens opostas.

Retry continua útil como rede de segurança (por exemplo, para o timeout de lock), mas não é a defesa principal.

### 5. `UNIQUE (order_id, lot_id)`, e o back valida antes do banco

A constraint passa de `(order_id)` para `(order_id, lot_id)` (`reservations_order_lot_unique`). Ela impede que um pedido
repetido, ou o mesmo lote duas vezes no mesmo pedido, segure estoque duas vezes.

O caso do lote repetido mostra por que ela importa. Com `[A×2, A×2]` na mesma transação:

- o segundo `FOR UPDATE` em A não espera, porque a transação já tem o lock;
- os dois `LotStock` partem do mesmo `available`, e o segundo `save` apaga o primeiro (lost update dentro do pedido);
- o segundo `INSERT` da reserva bate na constraint, e o rollback desfaz tudo.

Mesmo assim, **a proteção principal fica no back**: o command recusa `lotId` repetido antes de travar qualquer linha. O
banco é a última camada (**defesa em profundidade**). Validar no back:

- falha cedo, sem pegar lock;
- devolve um erro claro ("lote repetido no pedido") em vez de uma `DataIntegrityViolationException` genérica;
- permite um log com contexto (`orderId`, `lotId` repetido).

## Alternativas

- **Um pedido, um lote.** Mantinha a V2 como estava, mas obrigava quem compra Pista e Camarote a fazer dois pedidos,
  com dois pagamentos e duas expirações.
- **Permitir lotes sobrepostos no mesmo setor.** Mexeria numa regra do catálogo já decidida e testada, sem ganho claro.
- **Inventory confere "mesmo evento" e o limite de 4.** Daria uma checagem já no passo 3, mas colocaria regras do
  pedido no módulo errado, que teriam de sair de lá no passo 4. Para "mesmo evento", ainda exigiria `eventId` no
  `LotStock`.
- **Só o `UNIQUE` contra lote repetido.** Funciona, mas o erro chega tarde (depois dos locks) e sem contexto.

## Consequências

**Positivas**

- Um pedido cobre a compra inteira: um pagamento e uma expiração.
- Tudo ou nada: nunca fica uma parte do pedido reservada.
- Sem deadlock entre pedidos com os mesmos lotes.
- Cada regra tem um dono: estoque no inventory, regras do pedido no `Order`.

**Negativas**

- Até o passo 4, "mesmo evento", "setor sem repetir" e o limite de 4 não são conferidos por ninguém.
- Um pedido com vários lotes segura vários locks ao mesmo tempo, e a fila do ADR 0004 cresce em lotes disputados.
- **Meia-entrada (#20):** com um item por setor, inteira e meia do mesmo setor não cabem em itens separados. O
  `MODELAGEM.md` ainda tem `ticket_type` em `order_items` e `reservations`. Isso precisa ser resolvido no #20 (por
  exemplo, quantidades por tipo dentro do item).

## Referências

- [ADR 0003: Módulo `inventory` separado do catálogo](0003-inventory-module.md)
- [ADR 0004: Lock pessimista para reservar estoque](0004-pessimistic-lock-for-stock.md)
- Issue #21
- [Postgres: Deadlocks](https://www.postgresql.org/docs/current/explicit-locking.html#LOCKING-DEADLOCKS)
