---------------- MODULE BookwormCheckout ----------------
\* A bounded model of the Book Worm checkout state machine.
\*
\* Scope: each order reserves one copy of one book. The model checks order
\* status, reservation release, capture, cancel, expiry and idempotent retry.
\* The arithmetic for multi-copy orders is covered by the pricing and
\* concurrency tests against the real services.
\*
\* Place   creates a PENDING_PAYMENT order and increments reserved.
\* Pay     captures a PENDING order, decrements onHand and reserved, charges once.
\* Retry   returns the stored result of a paid order and changes nothing.
\* Cancel  releases a PENDING reservation.
\* Expire  releases a PENDING reservation when the payment window closes.
EXTENDS Naturals, FiniteSets, TLC

CONSTANTS Orders, InitialStock
VARIABLES onHand, reserved, status, charges

vars == <<onHand, reserved, status, charges>>

PendingOrders == {o \in Orders : status[o] = "PENDING"}
PaidOrders == {o \in Orders : status[o] = "PAID"}
PendingCount == Cardinality(PendingOrders)
PaidCount == Cardinality(PaidOrders)

TypeOK ==
    /\ onHand \in 0..InitialStock
    /\ reserved \in 0..InitialStock
    /\ status \in [Orders -> {"NONE", "PENDING", "PAID", "CANCELLED", "EXPIRED"}]
    /\ charges \in [Orders -> 0..4]

Init ==
    /\ onHand = InitialStock
    /\ reserved = 0
    /\ status = [o \in Orders |-> "NONE"]
    /\ charges = [o \in Orders |-> 0]

Place(o) ==
    /\ status[o] = "NONE"
    /\ reserved < onHand
    /\ status' = [status EXCEPT ![o] = "PENDING"]
    /\ reserved' = reserved + 1
    /\ onHand' = onHand
    /\ charges' = charges

Pay(o) ==
    /\ status[o] = "PENDING"
    /\ reserved > 0
    /\ status' = [status EXCEPT ![o] = "PAID"]
    /\ onHand' = onHand - 1
    /\ reserved' = reserved - 1
    /\ charges' = [charges EXCEPT ![o] = charges[o] + 1]

IdempotentRetry(o) ==
    /\ status[o] = "PAID"
    /\ UNCHANGED vars

Cancel(o) ==
    /\ status[o] = "PENDING"
    /\ status' = [status EXCEPT ![o] = "CANCELLED"]
    /\ reserved' = reserved - 1
    /\ UNCHANGED <<onHand, charges>>

Expire(o) ==
    /\ status[o] = "PENDING"
    /\ status' = [status EXCEPT ![o] = "EXPIRED"]
    /\ reserved' = reserved - 1
    /\ UNCHANGED <<onHand, charges>>

Next == \E o \in Orders : Place(o) \/ Pay(o) \/ IdempotentRetry(o) \/ Cancel(o) \/ Expire(o)

Spec == Init /\ [][Next]_vars

StockNonNegative == onHand >= 0
ReservedNonNegative == reserved >= 0
NoOversell == reserved <= onHand
ReservationExact == reserved = PendingCount
Conservation == onHand + PaidCount = InitialStock
AtMostOneCharge == \A o \in Orders : charges[o] <= 1

====
