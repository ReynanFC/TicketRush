# 0006. Módulo `order`: recorte de estados, expiração e máquina de estados

- **Status:** aceito
- **Data:** 2026-11-30

## Contexto

O passo 4 traz o pedido. O `MODELAGEM.md` desenha o destino final do `order-service`: 11 estados, saga com
pagamento e estorno, validadores em cadeia, SSE e mensagens pelo RabbitMQ. Quase nada disso tem quem dispare as
transições hoje: não existe pagamento, identity nem fila.

Ao mesmo tempo, o passo 3 deixou pendências que são do pedido:

- "mesmo evento", "setor sem repetir" e o limite de 4 ingressos ([ADR 0005](0005-multi-lot-reservation.md));
- a expiração de 10 minutos: a `Reservation` já tem `expiresAt` e `expire()`, mas ninguém chama;
- o `POST /reservations` provisório (#17), que existe só até o pedido assumir.

## Decisão

### 1. Recorte mínimo de estados

```
CREATED ──reserved──► AWAITING_PAYMENT ──pay (fake)──► PAID
   │                        │      │
   └──rejected──► REJECTED  │      └──cancel──► CANCELLED   (libera as reservas)
                            └──10 min──► EXPIRED            (o estoque já voltou)
```

- **REJECTED** registra a tentativa sem estoque: o pedido existe, com o motivo.
- **Pagamento fake:** um endpoint marca o pedido como PAID e confirma as reservas. Os estados de pagamento e estorno
  (`PROCESSING_PAYMENT`, `CONFIRMING`, `REFUNDING`...) entram junto com o payment-service.

### 2. Máquina de estados com o padrão State

`OrderState` é uma `sealed interface`. Cada estado é um objeto que decide as próprias transições:
`on(event) → Transition(next, actions)`.

- Cada estado lista só os eventos que espera; o resto cai num `else` e é ignorado. Os estados finais nem têm `when`.
  Troca consciente: um evento novo **compila** sem que nenhum estado decida nada (cai no `else` de todos). Quem
  protege isso são os testes do `OrderStateTest`, e não o compilador.
- Um evento sem transição a partir do estado atual é **ignorado e registrado em log**, não é erro. É uma duplicata ou
  um atraso (MODELAGEM.md, seção 5.1), e isso vai importar quando as mensagens chegarem duas vezes (passo 5).
- O estado não executa efeitos (reservar, liberar). Ele devolve **ações**, e o caso de uso as executa pelas portas.
  Assim o domínio continua sem dependências e testável sem fakes.

### 3. Inventory é dono do relógio, order reage

```
@Scheduled no inventory
  └─ acha reservas PENDING vencidas → expire() → devolve o estoque
       └─ publica ReservationsExpired(orderId)   (inventory/api)
            └─ listener do order → AWAITING_PAYMENT → EXPIRED
```

É o mesmo desenho do destino final, onde o inventory agenda o `expire-check` numa fila com TTL. No passo 5 ou 6,
só o `@Scheduled` é trocado pela fila; o order não muda.

### 4. Comunicação entre módulos

- O order só importa os pacotes `api` dos outros módulos (regra do [ADR 0003](0003-inventory-module.md)).
- **catalog/api** ganha uma consulta: os dados de cada lote para a compra (evento, setor, preço e se está à venda).
  "À venda" é decidido pelo próprio catalog no momento da consulta (`Event.isPublished` e `Lot.isOnSaleAt`), para
  a regra não se repetir no order (#34). A versão anterior expunha o status e a janela de venda. O preço é **copiado** para o `OrderItem`: se o organizador mudar algo depois, o pedido mantém o que
  foi vendido.
- **inventory/api** ganha uma fachada: reservar, confirmar e liberar as reservas de um pedido. As chamadas são em
  processo e entram na transação do order: criar o pedido e reservar é tudo ou nada.
- O `POST /reservations` provisório sai; o `POST /orders` assume.

## Alternativas

- **Os 11 estados já agora, com pagamento simulado.** Mais completo, mas metade dos estados não teria quem disparasse
  as transições, e os testes provariam um fluxo que ainda não existe.
- **Order expira e manda liberar.** Mais simples hoje, mas inverte o dono do relógio em relação ao destino final e
  obrigaria a mexer no order no passo 6.
- **`enum` + `when` no `Order`**, como o `Reservation`. Mais curto, mas as regras de cada estado ficariam espalhadas
  num `Order` que cresce a cada estado novo.
- **Order chamando os use cases do inventory direto.** Funciona, mas o order passaria a depender de pacotes internos
  do inventory, e a extração do passo 6 ficaria mais difícil.

## Consequências

**Positivas**

- As regras do ADR 0005 finalmente têm dono e são conferidas.
- A expiração devolve o estoque sozinha, sem depender de o comprador voltar.
- Cada estado é pequeno e testável isoladamente.
- Trocar o `@Scheduled` pela fila (passo 5 ou 6) não mexe no order.

**Negativas**

- **Corrida entre pagar e expirar:** o comprador paga no segundo em que a reserva vence. A reserva é a árbitra: quem
  travar primeiro vence, e o outro vê o status novo (`confirm()` em EXPIRED falha; `expire()` em CONFIRMED não faz
  nada). Precisa de lock nas reservas e de um teste de concorrência.
- O `@Scheduled` varre a tabela a cada intervalo. Com várias instâncias da aplicação, duas varreduras podem pegar as
  mesmas reservas (`FOR UPDATE SKIP LOCKED` resolve).
- A expiração não é exata: uma reserva vence entre `expiresAt` e `expiresAt` + o intervalo da varredura.
- Sem identity, o `userId` vem no corpo da requisição, e o limite por CPF fica para depois.

## Referências

- [ADR 0003: Módulo `inventory` separado do catálogo](0003-inventory-module.md)
- [ADR 0005: Reserva de vários lotes por pedido](0005-multi-lot-reservation.md)
- `MODELAGEM.md`, seções 5.1 (estados do pedido), 6.2 (pagamento depois da expiração) e 7.2 (classes do order)
- [Refactoring Guru: State](https://refactoring.guru/design-patterns/state)
