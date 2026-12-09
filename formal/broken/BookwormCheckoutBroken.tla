---------------- MODULE BookwormCheckoutBroken ----------------
\* The same state machine with the idempotency guard removed.
\* Pay may finalize an order that is already PAID and does not check the
\* reservation, so a second request can charge twice and release stock twice.
\* TLC must find the counterexample.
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

\* DEFECT: a paid order can be paid again, and the reservation is not checked.
Pay(o) ==
    /\ status[o] \in {"PENDING", "PAID"}
    /\ onHand > 0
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
