package edu.atm.prototype;

import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class MockScreenSessionTest {
    static class TestClock extends Clock {
        long now;
        public ZoneId getZone(){return ZoneOffset.UTC;}
        public Clock withZone(ZoneId z){return this;}
        public Instant instant(){return Instant.ofEpochMilli(now);}
    }
    @Test void countdownStartsImmediatelyAndExpiresWithoutReload() {
        var clock=new TestClock();var mock=new MockScreenSession(clock);
        assertEquals(36,mock.preview("card","normal").remainingSeconds());
        clock.now=1001;assertEquals(35,mock.view().remainingSeconds());
        clock.now=36000;assertEquals("timeout",mock.view().screen());
        assertNull(mock.view().amount());
    }
    @Test void repeatedSubmitDoesNotRestartProcessing() throws Exception {
        var clock=new TestClock();var mock=new MockScreenSession(clock);
        mock.preview("confirm","normal");
        try(var pool=Executors.newFixedThreadPool(4)) {
            for(int i=0;i<20;i++)pool.submit(()->mock.action("submit",null));
        }
        clock.now=1300;assertEquals("cash",mock.view().screen());
        mock.action("takeCash",null);mock.action("services",null);mock.action("done",null);mock.action("takeCard",null);mock.action("finish",null);
        assertEquals("standby",mock.view().screen());assertNull(mock.view().amount());
    }
    @Test void scenariosAreOnlyMockResultsAndBalanceNeverChanges() {
        var clock=new TestClock();var mock=new MockScreenSession(clock);
        mock.preview("processing","dispenseFailure");clock.now=1300;assertEquals("failure",mock.view().screen());
        mock.preview("processing","timeout");clock.now=2600;assertEquals("timeout",mock.view().screen());
        mock.preview("menu","normal");assertNull(mock.view().balance());
        assertEquals(MockSettings.BALANCE,mock.action("balance",null).balance());
        mock.action("select",1000L);mock.action("cancel",null);assertNull(mock.view().amount());
        mock.preview("menu","normal");assertEquals(MockSettings.BALANCE,mock.action("balance",null).balance());
    }
    @Test void emptyDispensePlanDoesNotAllowCashCollection() {
        var clock = new TestClock();
        var mock = new MockScreenSession(clock);
        mock.preview("menu", "normal");
        mock.action("select", 105L);
        assertEquals("processing", mock.action("submit", null).screen());

        clock.now = MockSettings.PROCESS_MILLIS;
        var failed = mock.view();
        assertEquals("failure", failed.screen());
        assertTrue(failed.cashBundle().isEmpty());
        assertNull(failed.transactionTime());
        assertEquals("failure", mock.action("takeCash", null).screen());

        clock.now += MockSettings.DEVICE_MILLIS;
        assertEquals("card", mock.view().screen());
    }

    @Test void invalidInputsAndIndependentSessions() {
        var first=new MockScreenSession(Clock.systemUTC());var second=new MockScreenSession(Clock.systemUTC());
        first.preview("menu","normal");assertEquals("standby",second.view().screen());
        assertThrows(IllegalArgumentException.class,()->first.action("select",-1L));
        assertThrows(IllegalArgumentException.class,()->first.preview("unknown","normal"));
        assertEquals("menu",first.action("takeCash",null).screen());
    }
}
