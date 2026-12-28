package com.platform.catalog;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReservationsTest {
    @Test void aggregatesDuplicateLinesBeforeCheckingAvailability() {
        var line=new Reservations.Line(1,2);
        assertEquals(Map.of(1L,4),Reservations.combine(new Reservations.Request(1,List.of(line,line))));
    }
    @Test void expiryCannotUndoAnUncertainPaymentOrCommittedSale() {
        assertEquals("EXPIRED",Reservations.next("HELD","lock",true));
        assertEquals("LOCKED",Reservations.next("LOCKED","expire",true));
        assertEquals("COMMITTED",Reservations.next("COMMITTED","release",true));
        assertEquals("RELEASED",Reservations.next("RELEASED","release",true));
    }
}
